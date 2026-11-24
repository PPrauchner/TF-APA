package org.sbpo2025.challenge;

import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

/**
 * Per-run log: effective configuration, seed, commit, time and objective of each phase, and
 * the reason the run ended.
 */
public final class RunLog {
    private final PrintStream out;
    private final String commit;

    /**
     * @param out where the log lines go
     * @param commit hash of the commit being run
     */
    public RunLog(PrintStream out, String commit) {
        this.out = out;
        this.commit = commit;
    }

    /**
     * Log to standard output, tagged with the current git commit.
     *
     * @return the log
     */
    public static RunLog toStandardOutput() {
        return new RunLog(System.out, resolveCommit());
    }

    /**
     * Prints the header: commit, seed and effective configuration.
     *
     * @param config the configuration in force
     */
    public void start(WaveConfig config) {
        out.println("commit: " + commit);
        out.println("seed: " + config.seed());
        out.println("configuration:");
        config.describe().lines().forEach(line -> out.println("  " + line));
    }

    /**
     * Records the end of a phase.
     *
     * @param name phase name
     * @param millis time the phase took
     * @param objective objective value at the end of the phase
     */
    public void phase(String name, long millis, Fraction objective) {
        out.println(name + ": " + millis + " ms, objective " + objective.numerator() + "/" + objective.denominator()
                + " (" + (double) objective.numerator() / objective.denominator() + ")");
    }

    /**
     * Records a fact about the run that is not a phase result (e.g. how phase two ended).
     *
     * @param key what the line is about
     * @param value the fact
     */
    public void detail(String key, String value) {
        out.println(key + ": " + value);
    }

    /**
     * Records why the run ended.
     *
     * @param reason termination reason
     */
    public void finish(String reason) {
        out.println("termination: " + reason);
    }

    private static String resolveCommit() {
        try {
            Process process = new ProcessBuilder("git", "rev-parse", "--short", "HEAD")
                    .redirectErrorStream(true)
                    .start();
            if (!process.waitFor(5, TimeUnit.SECONDS) || process.exitValue() != 0) {
                return "unknown";
            }
            String hash = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            return hash.isEmpty() ? "unknown" : hash;
        } catch (java.io.IOException | InterruptedException e) {
            return "unknown";
        }
    }
}
