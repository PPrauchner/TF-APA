package org.sbpo2025.challenge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.sbpo2025.challenge.PhaseOneComparison.Row;
import org.sbpo2025.challenge.PhaseOneComparison.Verdict;

class PhaseOneComparisonTest {

    @Test
    void sumsAreNormalizedByTheBestKnownAndRawIsPlain() {
        PhaseOneComparison result = PhaseOneComparison.of(List.of(
                new Row("i1", 10, 5, 8),
                new Row("i2", 4, 4, 2)));

        assertEquals(0.5 + 1.0, result.normalizedAisles(), 1e-9);
        assertEquals(0.8 + 0.5, result.normalizedOrders(), 1e-9);
        assertEquals(9.0, result.rawAisles(), 1e-9);
        assertEquals(10.0, result.rawOrders(), 1e-9);
    }

    @Test
    void theHigherNormalizedSumDecides() {
        // aisles wins everywhere, but never in a way where orders is a useful complement.
        PhaseOneComparison result = PhaseOneComparison.of(List.of(
                new Row("i1", 10, 9, 5),
                new Row("i2", 10, 9, 5)));

        assertEquals(Verdict.AISLES, result.verdict());
        assertFalse(result.rawRegression());
    }

    @Test
    void ordersWinsWhenItHasTheHigherNormalizedSum() {
        PhaseOneComparison result = PhaseOneComparison.of(List.of(
                new Row("i1", 10, 5, 9),
                new Row("i2", 10, 5, 9)));

        assertEquals(Verdict.ORDERS, result.verdict());
    }

    @Test
    void rawSumFlagsARegressionWhenItDisagreesWithTheNormalizedWinner() {
        // aisles wins on normalized (small instance), orders wins on raw (large instance).
        PhaseOneComparison result = PhaseOneComparison.of(List.of(
                new Row("small", 2, 2, 1),
                new Row("small2", 2, 2, 1),
                new Row("big", 1000, 700, 710)));

        assertEquals(Verdict.AISLES, result.verdict());
        assertTrue(result.rawRegression());
    }

    @Test
    void closeSumsAreInconclusiveAndTheSimplerRepresentationWins() {
        PhaseOneComparison result = PhaseOneComparison.of(List.of(
                new Row("i1", 100, 80, 80.01),
                new Row("i2", 100, 70, 70.01)));

        assertEquals(Verdict.INCONCLUSIVE_ORDERS, result.verdict());
    }

    @Test
    void complementaryRepresentationsCanCoexist() {
        // each one wins half of the instances by a wide margin: the per-instance best beats either.
        PhaseOneComparison result = PhaseOneComparison.of(List.of(
                new Row("i1", 10, 10, 5),
                new Row("i2", 10, 5, 10)));

        assertEquals(Verdict.BOTH, result.verdict());
    }
}
