package org.sbpo2025.challenge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import org.junit.jupiter.api.Test;

/** The 5 orders x 5 items x 5 aisles example of the official problem description (optimum 5). */
class PaperExampleTest {
    static final Instance EXAMPLE = Instance.of(
            TestInstances.rows(
                    TestInstances.row(0, 3, 2, 1),
                    TestInstances.row(1, 1, 3, 1),
                    TestInstances.row(2, 1, 4, 2),
                    TestInstances.row(0, 1, 2, 2, 3, 1, 4, 1),
                    TestInstances.row(1, 1)),
            TestInstances.rows(
                    TestInstances.row(0, 2, 1, 1, 2, 1, 4, 1),
                    TestInstances.row(0, 2, 1, 1, 2, 2, 4, 1),
                    TestInstances.row(1, 2, 3, 1, 4, 2),
                    TestInstances.row(0, 2, 1, 1, 3, 1, 4, 1),
                    TestInstances.row(1, 1, 2, 2, 3, 1, 4, 2)),
            5,
            5,
            12);

    private final SolutionEvaluator evaluator = new SolutionEvaluator(EXAMPLE);

    @Test
    void thePdfWavesAreFeasibleWithTheDocumentedObjectives() {
        assertWave(Set.of(0, 4), Set.of(0, 1), 5, 2);
        assertWave(Set.of(0, 2, 3), Set.of(1, 3, 4), 12, 3);
        assertWave(Set.of(0, 1, 2, 4), Set.of(1, 3), 10, 2);
    }

    @Test
    void noWaveBeatsFive() {
        Fraction best = new Fraction(0, 1);
        for (int orderMask = 1; orderMask < 32; orderMask++) {
            for (int aisleMask = 1; aisleMask < 32; aisleMask++) {
                ChallengeSolution solution = new ChallengeSolution(bits(orderMask), bits(aisleMask));
                if (evaluator.isFeasible(solution) && evaluator.objective(solution).compareTo(best) > 0) {
                    best = evaluator.objective(solution);
                }
            }
        }
        assertEquals(0, best.compareTo(new Fraction(5, 1)));
    }

    @Test
    void rejectsAWaveWithoutEnoughStock() {
        // order 3 needs 2 of item 2 and aisle 0 only has 1
        assertFalse(evaluator.isFeasible(new ChallengeSolution(Set.of(3, 4), Set.of(0))));
    }

    private void assertWave(Set<Integer> orders, Set<Integer> aisles, long units, long aisleCount) {
        ChallengeSolution solution = new ChallengeSolution(orders, aisles);
        assertTrue(evaluator.isFeasible(solution));
        assertEquals(0, evaluator.objective(solution).compareTo(new Fraction(units, aisleCount)));
    }

    private static Set<Integer> bits(int mask) {
        Set<Integer> set = new java.util.TreeSet<>();
        for (int i = 0; i < 5; i++) {
            if ((mask & (1 << i)) != 0) {
                set.add(i);
            }
        }
        return set;
    }
}
