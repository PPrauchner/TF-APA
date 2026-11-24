package org.sbpo2025.challenge;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Runs phase two (Dinkelbach over CP-SAT, see {@link PhaseTwoWorker}) in a child JVM.
 *
 * <p>The CP-SAT native memory lives outside the Java heap, and running out of it kills the
 * process without a catchable error. Running the solver in a child keeps that failure away
 * from the main JVM: if the child dies, is killed at the deadline or never loads the native
 * library, the main JVM still holds the phase one solution and exits normally.
 *
 * <p>The child writes every improvement to a new numbered file in a shared directory
 * ({@link #solutionFile}); it never replaces a file, so the parent can read one while the child
 * writes the next. While it waits, the parent picks up each new file and hands it to the
 * caller, which writes it to the official output at once: an improvement is on disk even if the
 * parent itself is stopped before the child ends.
 *
 * <p>The numbers below are first estimates, to be calibrated in issue #11.
 */
public final class ChildProcessPhaseTwo implements PhaseTwo {
    /**
     * Above this many order and aisle terms, phase two is skipped. The largest official
     * instance (x-0014) has about 350 thousand terms, so this only guards against inputs far
     * outside the official set.
     */
    static final long MAX_MODEL_TERMS = 5_000_000L;
    /** Java heap of the child; CP-SAT native memory comes on top of it. */
    static final String CHILD_HEAP = "-Xmx4g";
    /** Below this much usable time, starting a JVM and a solver is not worth it. */
    static final long MIN_USABLE_MILLIS = 5_000L;
    /**
     * How long past the deadline the parent waits before killing the child; capped at half the
     * reserve so the kill always happens inside it.
     */
    static final long KILL_GRACE_MILLIS = 3_000L;
    /** How often the parent looks for a new solution file while the child runs. */
    static final long POLL_MILLIS = 1_000L;

    private static final String SOLUTION_PREFIX = "solution-";
    private static final String SOLUTION_SUFFIX = ".txt";

    private final String javaExecutable;
    private final String classPath;

    /** Child that runs on the same Java and class path as the current JVM. */
    public ChildProcessPhaseTwo() {
        this(Path.of(System.getProperty("java.home"), "bin", "java").toString(), System.getProperty("java.class.path"));
    }

    /**
     * @param javaExecutable the {@code java} binary that runs the child
     * @param classPath class path of the child; tests pass one without OR-Tools to simulate
     *     a missing native library
     */
    ChildProcessPhaseTwo(String javaExecutable, String classPath) {
        this.javaExecutable = javaExecutable;
        this.classPath = classPath;
    }

    /**
     * Where the child writes its {@code index}-th improvement (1, 2, ...).
     *
     * @param directory directory shared by parent and child
     * @param index sequence number of the improvement
     * @return the file for that improvement
     */
    static Path solutionFile(Path directory, int index) {
        return directory.resolve(SOLUTION_PREFIX + index + SOLUTION_SUFFIX);
    }

    @Override
    public Outcome improve(Instance instance, ChallengeSolution start, RunBudget budget, WaveConfig config,
            Consumer<ChallengeSolution> candidates) throws IOException, InterruptedException {
        long terms = (long) instance.orderItem.length + instance.aisleItem.length;
        if (terms > MAX_MODEL_TERMS) {
            return new Outcome(null, "skipped: model too large (" + terms + " terms > " + MAX_MODEL_TERMS + ")");
        }
        if (budget.usableMillis() < MIN_USABLE_MILLIS) {
            return new Outcome(null, "skipped: " + budget.usableMillis() + " ms usable");
        }

        Path directory = Files.createTempDirectory("wave-phase-two");
        try {
            Path problem = directory.resolve("problem.bin");
            Path solutions = Files.createDirectory(directory.resolve("solutions"));
            new PhaseTwoProblem(instance, start).write(problem);
            long deadline = System.currentTimeMillis() + budget.usableMillis();
            long killAt = deadline + Math.min(KILL_GRACE_MILLIS, config.reserveMillis() / 2);

            Watcher watcher = new Watcher(solutions, candidates);
            String status = run(List.of(
                    javaExecutable,
                    CHILD_HEAP,
                    "-Djava.library.path=" + System.getProperty("java.library.path", ""),
                    "-cp", classPath,
                    PhaseTwoWorker.class.getName(),
                    problem.toString(),
                    solutions.toString(),
                    Long.toString(deadline),
                    Long.toString(config.seed()),
                    config.phaseTwo() == WaveConfig.PhaseTwo.FAIL ? PhaseTwoWorker.MODE_FAIL : PhaseTwoWorker.MODE_SOLVE),
                    killAt, watcher);

            watcher.poll(); // a solution written just before the child ended
            if (watcher.lastIndex == 0) {
                return new Outcome(null, status + ", no solution written");
            }
            if (watcher.last == null) {
                return new Outcome(null, status + ", unreadable solution: " + watcher.lastError);
            }
            return new Outcome(watcher.last, status);
        } finally {
            deleteRecursively(directory);
        }
    }

    /**
     * Starts the child and waits for it until {@code killAt}, polling for new solutions; kills
     * it after that.
     */
    private static String run(List<String> command, long killAt, Watcher watcher)
            throws IOException, InterruptedException {
        Process child = new ProcessBuilder(command)
                .redirectOutput(ProcessBuilder.Redirect.INHERIT)
                .redirectError(ProcessBuilder.Redirect.INHERIT)
                .start();
        // If the main JVM is stopped (e.g. by timeout), the child must not outlive it.
        Thread killer = new Thread(child::destroyForcibly);
        try {
            Runtime.getRuntime().addShutdownHook(killer);
        } catch (IllegalStateException e) {
            // The JVM is already shutting down: no hook can be added, so do not leave an orphan.
            child.destroyForcibly();
            throw new IOException("JVM shutting down; phase two child stopped", e);
        }
        try {
            while (true) {
                long wait = killAt - System.currentTimeMillis();
                if (wait <= 0) {
                    child.destroyForcibly();
                    child.waitFor(2, TimeUnit.SECONDS);
                    return "child killed at the deadline";
                }
                if (child.waitFor(Math.min(POLL_MILLIS, wait), TimeUnit.MILLISECONDS)) {
                    return "child exit " + child.exitValue();
                }
                watcher.poll();
            }
        } catch (Throwable t) {
            // Interrupted, or reading/forwarding a solution failed: never leave the child running.
            child.destroyForcibly();
            throw t;
        } finally {
            try {
                Runtime.getRuntime().removeShutdownHook(killer);
            } catch (IllegalStateException e) {
                // Already shutting down: the hook runs and kills the child.
            }
        }
    }

    /** Picks up the newest solution file the child wrote and hands it to the caller once. */
    private static final class Watcher {
        private final Path directory;
        private final Consumer<ChallengeSolution> candidates;
        int lastIndex;
        ChallengeSolution last;
        String lastError;

        Watcher(Path directory, Consumer<ChallengeSolution> candidates) {
            this.directory = directory;
            this.candidates = candidates;
        }

        void poll() throws IOException {
            Optional<Integer> newest = newestIndex();
            if (newest.isEmpty() || newest.get() <= lastIndex) {
                return;
            }
            lastIndex = newest.get();
            try {
                last = SolutionReader.read(solutionFile(directory, lastIndex));
                lastError = null;
                candidates.accept(last);
            } catch (IOException e) {
                last = null;
                lastError = e.getMessage();
            }
        }

        private Optional<Integer> newestIndex() throws IOException {
            try (Stream<Path> files = Files.list(directory)) {
                return files.map(path -> path.getFileName().toString())
                        .filter(name -> name.startsWith(SOLUTION_PREFIX) && name.endsWith(SOLUTION_SUFFIX))
                        .map(name -> name.substring(SOLUTION_PREFIX.length(), name.length() - SOLUTION_SUFFIX.length()))
                        .filter(number -> !number.isEmpty() && number.chars().allMatch(Character::isDigit))
                        .map(Integer::parseInt)
                        .max(Integer::compare);
            }
        }
    }

    private static void deleteRecursively(Path directory) {
        try (Stream<Path> paths = Files.walk(directory)) {
            paths.sorted(Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
        } catch (IOException e) {
            // A leftover temporary directory does not affect the solution.
        }
    }
}
