package org.sbpo2025.challenge;

import java.lang.management.ManagementFactory;
import java.util.function.LongSupplier;

/**
 * Time budget of a run, measured from the process start (JVM included). The last
 * {@code reserveMillis} are kept only for writing the output and exiting.
 */
public final class RunBudget {
    private final LongSupplier clock;
    private final long startMillis;
    private final long limitMillis;
    private final long reserveMillis;

    /**
     * @param clock current time in milliseconds
     * @param startMillis process start, on the same clock
     * @param limitMillis total budget
     * @param reserveMillis tail of the budget in which nothing new may start
     */
    public RunBudget(LongSupplier clock, long startMillis, long limitMillis, long reserveMillis) {
        this.clock = clock;
        this.startMillis = startMillis;
        this.limitMillis = limitMillis;
        this.reserveMillis = reserveMillis;
    }

    /**
     * Budget of the current process, started when the JVM started.
     *
     * @param config source of the limit and the reserve
     * @return the budget
     */
    public static RunBudget forProcess(WaveConfig config) {
        return new RunBudget(
                System::currentTimeMillis,
                ManagementFactory.getRuntimeMXBean().getStartTime(),
                config.timeLimitMillis(),
                config.reserveMillis());
    }

    /** @return milliseconds since the process start */
    public long elapsedMillis() {
        return clock.getAsLong() - startMillis;
    }

    /** @return milliseconds left before the reserve begins, never negative */
    public long usableMillis() {
        return Math.max(0, limitMillis - reserveMillis - elapsedMillis());
    }

    /** @return true while there is time outside the reserve to start new work */
    public boolean canStartNew() {
        return usableMillis() > 0;
    }
}
