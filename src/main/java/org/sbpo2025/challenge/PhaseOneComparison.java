package org.sbpo2025.challenge;

import java.util.List;

/**
 * Compares the two phase one representations (aisle-driven and order-driven) over the same
 * instances and applies the decision rule: the normalized sum decides, the raw sum breaks
 * ties and flags a regression, and an inconclusive result keeps the simpler representation
 * (orders).
 *
 * @param normalizedAisles sum over instances of objective / best known, for aisles
 * @param normalizedOrders same, for orders
 * @param rawAisles sum of the raw objectives, for aisles
 * @param rawOrders same, for orders
 * @param verdict the decision
 * @param rawRegression true when the raw sum favours the representation the normalized sum rejected;
 *     always false when the verdict came from the raw tie-break, since the normalized difference is then within the margin
 */
public record PhaseOneComparison(double normalizedAisles, double normalizedOrders, double rawAisles,
                                 double rawOrders, Verdict verdict, boolean rawRegression) {

    /** Relative margin below which two sums count as equal. */
    static final double TOLERANCE = 0.01;

    /** Outcome of the comparison. */
    public enum Verdict { AISLES, ORDERS, BOTH, INCONCLUSIVE_ORDERS }

    /**
     * Objective values of both representations on one instance.
     *
     * @param instance instance label
     * @param best best known objective of the instance (positive)
     * @param aisles objective reached by the aisle-driven phase one
     * @param orders objective reached by the order-driven phase one
     */
    public record Row(String instance, double best, double aisles, double orders) { }

    /**
     * Applies the decision rule to the per-instance results.
     *
     * @param rows one row per instance compared
     * @return sums and verdict
     */
    public static PhaseOneComparison of(List<Row> rows) {
        double normAisles = 0;
        double normOrders = 0;
        double normOracle = 0;
        double rawAisles = 0;
        double rawOrders = 0;
        for (Row row : rows) {
            double a = row.aisles() / row.best();
            double o = row.orders() / row.best();
            normAisles += a;
            normOrders += o;
            normOracle += Math.max(a, o);
            rawAisles += row.aisles();
            rawOrders += row.orders();
        }
        double margin = TOLERANCE * rows.size();
        double normDiff = normAisles - normOrders;
        double rawDiff = rawAisles - rawOrders;

        Verdict verdict;
        if (normOracle - Math.max(normAisles, normOrders) > margin) {
            verdict = Verdict.BOTH;
        } else if (Math.abs(normDiff) > margin) {
            verdict = normDiff > 0 ? Verdict.AISLES : Verdict.ORDERS;
        } else if (Math.abs(rawDiff) > TOLERANCE * Math.max(rawAisles, rawOrders)) {
            verdict = rawDiff > 0 ? Verdict.AISLES : Verdict.ORDERS;
        } else {
            verdict = Verdict.INCONCLUSIVE_ORDERS;
        }
        boolean regression = Math.abs(normDiff) > margin && normDiff * rawDiff < 0;
        return new PhaseOneComparison(normAisles, normOrders, rawAisles, rawOrders, verdict, regression);
    }
}
