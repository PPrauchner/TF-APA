package org.sbpo2025.challenge;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.util.Properties;

/**
 * Per-run log: effective configuration, seed, commit, time and objective of each phase, and
 * the reason the run ended.
 */
public final class RunLog {

    /**
     * Resource the build writes the commit into, looked up next to this class and not at the
     * root of the classpath: the shaded jar merges every dependency into one tree, and a
     * library shipping its own {@code /git.properties} would answer in its place — a build of
     * ours with no git would then report that library's commit as if it were ours. The
     * git-commit-id plugin in the pom writes it to this package's folder.
     */
    private static final String GIT_PROPERTIES = "git.properties";

    /** Key of the abbreviated hash inside {@link #GIT_PROPERTIES}. */
    private static final String COMMIT_KEY = "git.commit.id.abbrev";

    /** Key of the dirty working tree flag inside {@link #GIT_PROPERTIES}. */
    private static final String DIRTY_KEY = "git.dirty";

    /**
     * What the log says in place of a hash, when the jar was built without one. Spelled out,
     * because a bare {@code unknown} does not tell the reader that the result cannot be traced
     * back to a commit.
     */
    static final String NO_COMMIT = "unavailable (jar built without a git repository)";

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
     * Log to standard output, tagged with the commit the build recorded.
     *
     * @return the log
     */
    public static RunLog toStandardOutput() {
        return new RunLog(System.out, commitFromBuild());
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

    /**
     * Reads the commit out of the jar. Running {@code git} here would tie the log to the
     * working directory of the run and to git being installed, and the benchmark runs the jar
     * from wherever it likes, on machines that need no git at all.
     *
     * @return the commit, or {@link #NO_COMMIT}
     */
    static String commitFromBuild() {
        try (InputStream stream = RunLog.class.getResourceAsStream(GIT_PROPERTIES)) {
            return commitFrom(stream);
        } catch (IOException e) {
            return NO_COMMIT;
        }
    }

    /**
     * Reads the commit from the properties the build generated, marking a working tree that
     * had uncommitted changes: that hash alone does not reproduce the result.
     *
     * @param stream contents of {@link #GIT_PROPERTIES}, or null when the jar carries none
     * @return the hash, with {@code (dirty)} appended when the tree was dirty, or
     *     {@link #NO_COMMIT} when the build recorded no hash
     * @throws IOException if the properties cannot be read
     */
    static String commitFrom(InputStream stream) throws IOException {
        if (stream == null) {
            return NO_COMMIT;
        }
        Properties properties = new Properties();
        properties.load(stream);
        String hash = properties.getProperty(COMMIT_KEY, "").trim();
        if (hash.isEmpty()) {
            return NO_COMMIT;
        }
        return "true".equalsIgnoreCase(properties.getProperty(DIRTY_KEY, "").trim())
                ? hash + " (dirty)"
                : hash;
    }
}
