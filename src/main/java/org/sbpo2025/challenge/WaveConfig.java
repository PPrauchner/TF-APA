package org.sbpo2025.challenge;

import java.util.Locale;
import java.util.Properties;

/**
 * Run configuration read from {@code -Dwave.*} system properties, with the official values
 * as defaults.
 *
 * @param timeLimitMillis total time budget, counted from the process start
 * @param reserveMillis last stretch of the budget, used only to write the output and exit
 * @param seed fixed seed of the group's code
 * @param phaseOne representation used by the phase one heuristic
 * @param phaseTwo state of phase two (on, off, or on with an injected failure)
 * @param phaseOneIterations maximum number of moves sampled in phase one
 * @param phaseOneStagnation maximum consecutive samples without an improvement
 */
public record WaveConfig(long timeLimitMillis, long reserveMillis, long seed, PhaseOne phaseOne, PhaseTwo phaseTwo,
                         long phaseOneIterations, long phaseOneStagnation) {

    private static final long DEFAULT_ITERATIONS = 1_000;
    private static final long DEFAULT_STAGNATION = 500;

    public WaveConfig(long timeLimitMillis, long reserveMillis, long seed, PhaseOne phaseOne, PhaseTwo phaseTwo) {
        this(timeLimitMillis, reserveMillis, seed, phaseOne, phaseTwo, DEFAULT_ITERATIONS, DEFAULT_STAGNATION);
    }

    /** Returns a copy with the given seed, keeping all other fields unchanged. */
    public WaveConfig withSeed(long newSeed) {
        return new WaveConfig(timeLimitMillis, reserveMillis, newSeed, phaseOne, phaseTwo,
                phaseOneIterations, phaseOneStagnation);
    }

    /** Seed used when {@code wave.seed} is not set. */
    public static final long DEFAULT_SEED = 20250601L;

    /** Representation of the phase one solution. */
    public enum PhaseOne { AISLES, ORDERS }

    /** State of phase two; FAIL injects a solver failure to exercise the fallback. */
    public enum PhaseTwo { ON, OFF, FAIL }

    /**
     * Reads the configuration, falling back to the official defaults.
     *
     * @param properties source of the {@code wave.*} keys, usually {@link System#getProperties()}
     * @return the effective configuration
     * @throws IllegalArgumentException naming the property when a value is invalid
     */
    public static WaveConfig fromProperties(Properties properties) {
        return new WaveConfig(
                nonNegative(properties, "wave.timeLimitSeconds", 600) * 1000,
                nonNegative(properties, "wave.reserveSeconds", 15) * 1000,
                number(properties, "wave.seed", DEFAULT_SEED),
                choice(properties, "wave.phaseOne", PhaseOne.AISLES, PhaseOne.values()),
                choice(properties, "wave.phaseTwo", PhaseTwo.ON, PhaseTwo.values()),
                nonNegative(properties, "wave.phaseOneIterations", DEFAULT_ITERATIONS),
                nonNegative(properties, "wave.phaseOneStagnation", DEFAULT_STAGNATION));
    }

    /**
     * Lists every property with its effective value, one per line.
     *
     * @return the text printed in the run log
     */
    public String describe() {
        return "wave.timeLimitSeconds=" + timeLimitMillis / 1000 + "\n"
                + "wave.reserveSeconds=" + reserveMillis / 1000 + "\n"
                + "wave.seed=" + seed + "\n"
                + "wave.phaseOne=" + phaseOne.name().toLowerCase(Locale.ROOT) + "\n"
                + "wave.phaseTwo=" + phaseTwo.name().toLowerCase(Locale.ROOT) + "\n"
                + "wave.phaseOneIterations=" + phaseOneIterations + "\n"
                + "wave.phaseOneStagnation=" + phaseOneStagnation + "\n"
                + "wave.phaseOneRestarts=" + ParallelPhaseOne.RESTART_COUNT;
    }

    private static long nonNegative(Properties properties, String key, long fallback) {
        long value = number(properties, key, fallback);
        if (value < 0) {
            throw new IllegalArgumentException(key + " must not be negative: " + value);
        }
        return value;
    }

    private static long number(Properties properties, String key, long fallback) {
        String raw = properties.getProperty(key);
        if (raw == null) {
            return fallback;
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(key + " is not a number: " + raw, e);
        }
    }

    private static <E extends Enum<E>> E choice(Properties properties, String key, E fallback, E[] options) {
        String raw = properties.getProperty(key);
        if (raw == null) {
            return fallback;
        }
        for (E option : options) {
            if (option.name().equalsIgnoreCase(raw.trim())) {
                return option;
            }
        }
        throw new IllegalArgumentException(key + " has an invalid value: " + raw);
    }
}
