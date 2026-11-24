package org.sbpo2025.challenge;

/**
 * Improvement step that runs after phase one. It is a seam: production uses
 * {@link ChildProcessPhaseTwo}, and tests inject implementations that fail.
 *
 * <p>Whatever an implementation returns is only a candidate. {@link ChallengeSolver} keeps the
 * phase one solution unless the candidate is feasible and strictly better.
 */
@FunctionalInterface
public interface PhaseTwo {

    /**
     * Tries to improve the phase one solution within the budget.
     *
     * @param instance the instance being solved
     * @param start the phase one solution, feasible
     * @param budget time budget of the run; nothing may run into its reserve
     * @param config the run configuration (seed, injected failure)
     * @return the candidate (possibly null) and a status for the log
     * @throws Exception on any failure; the caller keeps the phase one solution
     */
    Outcome improve(Instance instance, ChallengeSolution start, RunBudget budget, WaveConfig config)
            throws Exception;

    /**
     * Result of phase two.
     *
     * @param candidate best solution phase two found, or null if it found none
     * @param status short description for the run log (how it ended)
     */
    record Outcome(ChallengeSolution candidate, String status) {
    }
}
