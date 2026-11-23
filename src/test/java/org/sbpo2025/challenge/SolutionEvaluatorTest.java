package org.sbpo2025.challenge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import org.junit.jupiter.api.Test;

class SolutionEvaluatorTest {
    // items 0..2; orders: o0={0:2}, o1={1:3}, o2={0:1,2:4}; aisles: a0={0:2,1:1}, a1={1:5,2:4}, a2={0:9}
    private final Instance instance = Instance.of(
            TestInstances.rows(TestInstances.row(0, 2), TestInstances.row(1, 3), TestInstances.row(0, 1, 2, 4)),
            TestInstances.rows(TestInstances.row(0, 2, 1, 1), TestInstances.row(1, 5, 2, 4), TestInstances.row(0, 9)),
            3,
            3,
            8);
    private final SolutionEvaluator evaluator = new SolutionEvaluator(instance);

    @Test
    void acceptsSolutionWithinBoundsAndStock() {
        assertTrue(evaluator.isFeasible(new ChallengeSolution(Set.of(0, 1), Set.of(0, 1))));
    }

    @Test
    void rejectsWhenStockOfAnItemIsShort() {
        // o1 needs 3 of item 1, but a0 only has 1
        assertFalse(evaluator.isFeasible(new ChallengeSolution(Set.of(1), Set.of(0))));
    }

    @Test
    void rejectsWaveBelowLowerBound() {
        assertFalse(evaluator.isFeasible(new ChallengeSolution(Set.of(0), Set.of(0))));
    }

    @Test
    void rejectsWaveAboveUpperBound() {
        // total units 2 + 3 + 5 = 10 > 8
        assertFalse(evaluator.isFeasible(new ChallengeSolution(Set.of(0, 1, 2), Set.of(0, 1, 2))));
    }

    @Test
    void rejectsEmptyOrNullAndOutOfRangeIndices() {
        assertFalse(evaluator.isFeasible(new ChallengeSolution(Set.of(), Set.of(0))));
        assertFalse(evaluator.isFeasible(new ChallengeSolution(Set.of(0), Set.of())));
        assertFalse(evaluator.isFeasible(new ChallengeSolution(Set.of(7), Set.of(0))));
        assertFalse(evaluator.isFeasible(new ChallengeSolution(Set.of(0), Set.of(-1))));
        assertFalse(evaluator.isFeasible(null));
    }

    @Test
    void objectiveIsExactFractionUnitsOverAisles() {
        Fraction objective = evaluator.objective(new ChallengeSolution(Set.of(0, 1), Set.of(0, 1)));
        assertEquals(5, objective.numerator());
        assertEquals(2, objective.denominator());
    }

    @Test
    void fractionsCompareWithoutFloatingPoint() {
        assertTrue(new Fraction(5, 2).compareTo(new Fraction(7, 3)) > 0);
        assertEquals(0, new Fraction(2, 4).compareTo(new Fraction(1, 2)));
        assertTrue(new Fraction(1, 3).compareTo(new Fraction(1, 2)) < 0);
    }

    @Test
    void largeFractionsDoNotOverflow() {
        assertTrue(new Fraction(Long.MAX_VALUE / 2, 3).compareTo(new Fraction(Long.MAX_VALUE / 2, 4)) > 0);
    }
}
