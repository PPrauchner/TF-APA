package org.sbpo2025.challenge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.sbpo2025.challenge.PhaseTwoComparison.Row;
import org.sbpo2025.challenge.PhaseTwoComparison.Verdict;

class PhaseTwoComparisonTest {

    @Test
    void keepsPhaseTwoWhenItGainsOnSmallAndOnLargeInstances() {
        PhaseTwoComparison result = PhaseTwoComparison.of(List.of(
                new Row("a/instance_0001.txt", 10, 8, 9),
                new Row("b/instance_0011.txt", 100, 60, 70)));

        assertEquals(Verdict.KEEP, result.verdict());
        assertEquals(2, result.improved());
        assertFalse(result.regression());
    }

    @Test
    void cutsPhaseTwoWhenItNeverImproves() {
        PhaseTwoComparison result = PhaseTwoComparison.of(List.of(
                new Row("a/instance_0001.txt", 10, 8, 8),
                new Row("x/instance_0012.txt", 100, 60, 60)));

        assertEquals(Verdict.CUT, result.verdict());
        assertEquals(0, result.improved());
    }

    @Test
    void cutsPhaseTwoWhenItOnlyGainsOnSmallInstances() {
        // the solver would not be worth its risk if the gain never shows where phase one is far from the best.
        PhaseTwoComparison result = PhaseTwoComparison.of(List.of(
                new Row("a/instance_0001.txt", 10, 8, 9),
                new Row("b/instance_0011.txt", 100, 60, 60)));

        assertEquals(Verdict.CUT, result.verdict());
        assertEquals(1, result.improved());
    }

    @Test
    void cutsPhaseTwoWhenItOnlyGainsOnLargeInstances() {
        PhaseTwoComparison result = PhaseTwoComparison.of(List.of(
                new Row("a/instance_0001.txt", 10, 8, 8),
                new Row("b/instance_0011.txt", 100, 60, 70)));

        assertEquals(Verdict.CUT, result.verdict());
    }

    @Test
    void anyInstanceGotWorseFlagsARegressionAndCuts() {
        PhaseTwoComparison result = PhaseTwoComparison.of(List.of(
                new Row("a/instance_0001.txt", 10, 8, 9),
                new Row("b/instance_0011.txt", 100, 60, 70),
                new Row("x/instance_0012.txt", 100, 60, 0)));

        assertTrue(result.regression());
        assertEquals(Verdict.CUT, result.verdict());
    }

    @Test
    void sumsTheGainNormalizedByTheBestKnown() {
        PhaseTwoComparison result = PhaseTwoComparison.of(List.of(
                new Row("a/instance_0001.txt", 10, 8, 9),
                new Row("b/instance_0011.txt", 100, 60, 70)));

        assertEquals(0.2, result.normalizedGain(), 1e-9);
    }
}
