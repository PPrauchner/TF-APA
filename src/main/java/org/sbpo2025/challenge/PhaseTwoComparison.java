package org.sbpo2025.challenge;

import java.util.List;

/**
 * Compares phase one alone with phase one followed by phase two, over the same instances, and
 * applies the decision gate of phase two: keep it only if it gains on at least one instance of
 * dataset {@code a} and on at least one of {@code b} or {@code x}, and never made an instance
 * worse. Otherwise it is cut.
 *
 * @param improved number of instances where phase two reached a strictly higher objective
 * @param normalizedGain sum over instances of (phase two - phase one) / best known
 * @param regression true when phase two ended below phase one on some instance
 * @param verdict the decision
 */
public record PhaseTwoComparison(int improved, double normalizedGain, boolean regression, Verdict verdict) {

    private static final String SMALL_DATASET_PREFIX = "a/";

    /** Outcome of the gate. */
    public enum Verdict { KEEP, CUT }

    /**
     * Objective values of both stages on one instance.
     *
     * @param instance instance label, with the dataset as prefix ({@code a/instance_0001.txt})
     * @param best best known objective of the instance (positive)
     * @param phaseOne objective after phase one only
     * @param phaseTwo objective after phase two
     */
    public record Row(String instance, double best, double phaseOne, double phaseTwo) { }

    /**
     * Applies the gate to the per-instance results.
     *
     * @param rows one row per instance compared
     * @return counts, gain and verdict
     */
    public static PhaseTwoComparison of(List<Row> rows) {
        int improved = 0;
        double gain = 0;
        boolean regression = false;
        boolean gainedSmall = false;
        boolean gainedLarge = false;
        for (Row row : rows) {
            gain += (row.phaseTwo() - row.phaseOne()) / row.best();
            if (row.phaseTwo() < row.phaseOne()) {
                regression = true;
            } else if (row.phaseTwo() > row.phaseOne()) {
                improved++;
                if (row.instance().startsWith(SMALL_DATASET_PREFIX)) {
                    gainedSmall = true;
                } else {
                    gainedLarge = true;
                }
            }
        }
        Verdict verdict = gainedSmall && gainedLarge && !regression ? Verdict.KEEP : Verdict.CUT;
        return new PhaseTwoComparison(improved, gain, regression, verdict);
    }
}
