package org.sbpo2025.challenge;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.TreeSet;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Searches the add, remove and swap neighborhood of a wave's selected orders. */
final class OrderPhaseOne {
    private final Instance instance;

    OrderPhaseOne(Instance instance) {
        this.instance = instance;
    }

    ChallengeSolution improve(ChallengeSolution floor, WaveConfig config, BooleanSupplier hasTime,
                              Consumer<ChallengeSolution> checkpoint) {
        SolutionEvaluator evaluator = new SolutionEvaluator(instance);
        SplittableRandom random = new SplittableRandom(config.seed());
        ChallengeSolution best = floor;
        Fraction bestValue = evaluator.objective(best);
        List<Integer> selected = new ArrayList<>(new TreeSet<>(best.orders()));
        long stale = 0;
        for (long iteration = 0; iteration < config.phaseOneIterations()
                && stale < config.phaseOneStagnation() && hasTime.getAsBoolean(); iteration++) {
            stale++;
            int move = random.nextInt(3);
            int remove = move == 0 ? -1 : selected.get(random.nextInt(selected.size()));
            int add = move == 1 ? -1 : random.nextInt(instance.orderCount);
            if (add >= 0 && best.orders().contains(add)) {
                continue;
            }

            long units = bestValue.numerator();
            if (remove >= 0) {
                units -= instance.orderUnits[remove];
            }
            if (add >= 0) {
                units += instance.orderUnits[add];
            }
            if (units < instance.waveLowerBound || units > instance.waveUpperBound
                    || (add < 0 && selected.size() == 1)) {
                continue;
            }

            Set<Integer> orders = new TreeSet<>(selected);
            orders.remove(remove);
            if (add >= 0) {
                orders.add(add);
            }
            Set<Integer> aisles = cover(orders, units, bestValue, hasTime);
            if (aisles == null) {
                continue;
            }
            best = new ChallengeSolution(orders, aisles);
            bestValue = new Fraction(units, aisles.size());
            selected = new ArrayList<>(orders);
            checkpoint.accept(best);
            stale = 0;
        }
        return best;
    }

    /** Picks the aisle covering the most remaining demanded units, breaking ties by index. */
    private Set<Integer> cover(Set<Integer> orders, long units, Fraction incumbent, BooleanSupplier hasTime) {
        long[] remaining = new long[instance.itemCount];
        for (int order : orders) {
            for (int k = instance.orderStart[order]; k < instance.orderStart[order + 1]; k++) {
                remaining[instance.orderItem[k]] += instance.orderQuantity[k];
            }
        }
        Set<Integer> aisles = new TreeSet<>();
        long uncovered = units;
        do {
            if (new Fraction(units, aisles.size() + 1).compareTo(incumbent) <= 0) {
                return null;
            }
            // One clock read per greedy step: the aisle scan below is the hot loop.
            if (!hasTime.getAsBoolean()) {
                return null;
            }
            int bestAisle = -1;
            long bestGain = 0;
            for (int aisle = 0; aisle < instance.aisleCount; aisle++) {
                if (aisles.contains(aisle)) {
                    continue;
                }
                long gain = 0;
                for (int k = instance.aisleStart[aisle]; k < instance.aisleStart[aisle + 1]; k++) {
                    gain += Math.min(remaining[instance.aisleItem[k]], instance.aisleQuantity[k]);
                }
                if (gain > bestGain || bestAisle < 0) {
                    bestGain = gain;
                    bestAisle = aisle;
                }
            }
            if (bestAisle < 0 || (bestGain == 0 && uncovered > 0)) {
                return null;
            }
            aisles.add(bestAisle);
            for (int k = instance.aisleStart[bestAisle]; k < instance.aisleStart[bestAisle + 1]; k++) {
                int item = instance.aisleItem[k];
                remaining[item] = Math.max(0, remaining[item] - instance.aisleQuantity[k]);
            }
            uncovered -= bestGain;
        } while (uncovered > 0);
        return aisles;
    }
}
