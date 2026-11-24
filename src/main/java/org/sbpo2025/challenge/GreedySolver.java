package org.sbpo2025.challenge;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeSet;

/**
 * Trivial greedy floor: visits every aisle, takes orders while the stock and the upper bound
 * allow, then drops the aisles the wave does not need. Deterministic.
 */
public final class GreedySolver {
    private final Instance instance;

    /**
     * @param instance the instance to solve
     */
    public GreedySolver(Instance instance) {
        this.instance = instance;
    }

    /**
     * Builds a feasible solution with at least one order and one aisle.
     *
     * @return the solution, or null when no ordering of orders reaches a feasible wave
     */
    public ChallengeSolution solve() {
        long[] stock = totalStock();
        List<Integer> byUnitsDescending = orderIndices(Comparator.comparingLong((Integer o) -> -instance.orderUnits[o]));
        List<Integer> byUnitsAscending = orderIndices(Comparator.comparingLong((Integer o) -> instance.orderUnits[o]));
        List<Integer> byIndex = orderIndices(Comparator.naturalOrder());

        for (List<Integer> sequence : List.of(byUnitsDescending, byUnitsAscending, byIndex)) {
            List<Integer> picked = pickOrders(sequence, stock);
            if (picked != null) {
                return new ChallengeSolution(new TreeSet<>(picked), new TreeSet<>(pruneAisles(picked, stock)));
            }
        }
        return null;
    }

    private long[] totalStock() {
        long[] stock = new long[instance.itemCount];
        for (int k = 0; k < instance.aisleItem.length; k++) {
            stock[instance.aisleItem[k]] += instance.aisleQuantity[k];
        }
        return stock;
    }

    private List<Integer> orderIndices(Comparator<Integer> comparator) {
        List<Integer> indices = new ArrayList<>(instance.orderCount);
        for (int order = 0; order < instance.orderCount; order++) {
            indices.add(order);
        }
        indices.sort(comparator);
        return indices;
    }

    /** Takes each order that still fits; returns null if the wave ends empty or below the lower bound. */
    private List<Integer> pickOrders(List<Integer> sequence, long[] stock) {
        long[] remaining = stock.clone();
        List<Integer> picked = new ArrayList<>();
        long units = 0;
        for (int order : sequence) {
            if (units + instance.orderUnits[order] > instance.waveUpperBound || !fits(order, remaining)) {
                continue;
            }
            for (int k = instance.orderStart[order]; k < instance.orderStart[order + 1]; k++) {
                remaining[instance.orderItem[k]] -= instance.orderQuantity[k];
            }
            units += instance.orderUnits[order];
            picked.add(order);
        }
        return picked.isEmpty() || units < instance.waveLowerBound ? null : picked;
    }

    private boolean fits(int order, long[] remaining) {
        for (int k = instance.orderStart[order]; k < instance.orderStart[order + 1]; k++) {
            if (remaining[instance.orderItem[k]] < instance.orderQuantity[k]) {
                return false;
            }
        }
        return true;
    }

    /** Removes aisles, least stocked first, while every demanded item stays covered; keeps at least one. */
    private List<Integer> pruneAisles(List<Integer> picked, long[] stock) {
        long[] spare = stock.clone();
        for (int order : picked) {
            for (int k = instance.orderStart[order]; k < instance.orderStart[order + 1]; k++) {
                spare[instance.orderItem[k]] -= instance.orderQuantity[k];
            }
        }
        long[] aisleUnits = new long[instance.aisleCount];
        List<Integer> kept = new ArrayList<>(instance.aisleCount);
        for (int aisle = 0; aisle < instance.aisleCount; aisle++) {
            for (int k = instance.aisleStart[aisle]; k < instance.aisleStart[aisle + 1]; k++) {
                aisleUnits[aisle] += instance.aisleQuantity[k];
            }
            kept.add(aisle);
        }
        List<Integer> candidates = new ArrayList<>(kept);
        candidates.sort(Comparator.comparingLong((Integer a) -> aisleUnits[a]));
        for (int aisle : candidates) {
            if (kept.size() == 1) {
                break;
            }
            if (removable(aisle, spare)) {
                for (int k = instance.aisleStart[aisle]; k < instance.aisleStart[aisle + 1]; k++) {
                    spare[instance.aisleItem[k]] -= instance.aisleQuantity[k];
                }
                kept.remove(Integer.valueOf(aisle));
            }
        }
        return kept;
    }

    private boolean removable(int aisle, long[] spare) {
        for (int k = instance.aisleStart[aisle]; k < instance.aisleStart[aisle + 1]; k++) {
            if (spare[instance.aisleItem[k]] < instance.aisleQuantity[k]) {
                return false;
            }
        }
        return true;
    }
}
