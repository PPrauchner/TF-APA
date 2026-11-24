package org.sbpo2025.challenge;

import java.util.Set;

/** Checks feasibility and computes the objective of a solution, equivalent to the official checker. */
public final class SolutionEvaluator {
    private final Instance instance;

    /**
     * @param instance the instance solutions are evaluated against
     */
    public SolutionEvaluator(Instance instance) {
        this.instance = instance;
    }

    /**
     * Tells whether the solution is non-empty, indexes valid orders and aisles, keeps the wave
     * within the bounds and has enough stock in the visited aisles for every item.
     *
     * @param solution the candidate solution, possibly null
     * @return true when feasible
     */
    public boolean isFeasible(ChallengeSolution solution) {
        if (solution == null || !hasValidIndices(solution)) {
            return false;
        }
        long[] picked = new long[instance.itemCount];
        long units = 0;
        for (int order : solution.orders()) {
            units += instance.orderUnits[order];
            for (int k = instance.orderStart[order]; k < instance.orderStart[order + 1]; k++) {
                picked[instance.orderItem[k]] += instance.orderQuantity[k];
            }
        }
        if (units < instance.waveLowerBound || units > instance.waveUpperBound) {
            return false;
        }
        long[] available = new long[instance.itemCount];
        for (int aisle : solution.aisles()) {
            for (int k = instance.aisleStart[aisle]; k < instance.aisleStart[aisle + 1]; k++) {
                available[instance.aisleItem[k]] += instance.aisleQuantity[k];
            }
        }
        for (int item = 0; item < instance.itemCount; item++) {
            if (picked[item] > available[item]) {
                return false;
            }
        }
        return true;
    }

    /**
     * Objective as the exact fraction units / aisles; zero for an empty solution.
     *
     * @param solution the solution to evaluate
     * @return total units of the wave over the number of visited aisles
     */
    public Fraction objective(ChallengeSolution solution) {
        if (solution == null || solution.orders() == null || solution.aisles() == null
                || solution.orders().isEmpty() || solution.aisles().isEmpty()) {
            return new Fraction(0, 1);
        }
        long units = 0;
        for (int order : solution.orders()) {
            units += instance.orderUnits[order];
        }
        return new Fraction(units, solution.aisles().size());
    }

    private boolean hasValidIndices(ChallengeSolution solution) {
        Set<Integer> orders = solution.orders();
        Set<Integer> aisles = solution.aisles();
        if (orders == null || aisles == null || orders.isEmpty() || aisles.isEmpty()) {
            return false;
        }
        for (int order : orders) {
            if (order < 0 || order >= instance.orderCount) {
                return false;
            }
        }
        for (int aisle : aisles) {
            if (aisle < 0 || aisle >= instance.aisleCount) {
                return false;
            }
        }
        return true;
    }
}
