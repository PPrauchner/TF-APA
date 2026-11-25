package org.sbpo2025.challenge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.TreeSet;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Searches the add, remove, and swap neighborhood of a wave's visited aisles. For each
 * candidate aisle set, orders are selected by a greedy multidimensional knapsack with repair.
 */
final class AislePhaseOne {
    private static final int DETAILED_REPAIR_FEASIBLE_LIMIT = 512;
    private static final int MAX_LB_REPAIR_ATTEMPTS = 32;

    private final Instance instance;
    private final int[] ordersByUnitsDesc;
    private final int[] ordersByUnitsAsc;
    private final long[] aisleTotalUnits;

    /**
     * Creates a phase-one heuristic guided by aisles for the given instance.
     *
     * @param instance indexed problem instance
     */
    AislePhaseOne(Instance instance) {
        this.instance = instance;
        this.ordersByUnitsDesc = sortOrders((a, b) -> {
            int cmp = Long.compare(instance.orderUnits[b], instance.orderUnits[a]);
            return cmp != 0 ? cmp : Integer.compare(a, b);
        });
        this.ordersByUnitsAsc = sortOrders((a, b) -> {
            int cmp = Long.compare(instance.orderUnits[a], instance.orderUnits[b]);
            return cmp != 0 ? cmp : Integer.compare(a, b);
        });
        this.aisleTotalUnits = new long[instance.aisleCount];
        for (int aisle = 0; aisle < instance.aisleCount; aisle++) {
            long sum = 0;
            for (int k = instance.aisleStart[aisle]; k < instance.aisleStart[aisle + 1]; k++) {
                sum += instance.aisleQuantity[k];
            }
            aisleTotalUnits[aisle] = sum;
        }
    }

    /**
     * Improves the greedy floor solution by exploring aisle add, remove, and swap moves
     * within the configured iteration, stagnation, and time budgets.
     *
     * @param floor initial feasible solution from {@link GreedySolver}
     * @param config run configuration (seed, iteration cap, stagnation cap)
     * @param hasTime supplies {@code true} while phase one remains within its time ceiling
     * @param checkpoint invoked immediately whenever a strictly better feasible solution is found
     * @return the best feasible solution found, never worse than {@code floor}
     */
    ChallengeSolution improve(
            ChallengeSolution floor,
            WaveConfig config,
            BooleanSupplier hasTime,
            Consumer<ChallengeSolution> checkpoint) {
        if (floor == null || instance.aisleCount == 0 || instance.orderCount == 0) {
            return floor;
        }
        SolutionEvaluator evaluator = new SolutionEvaluator(instance);
        SplittableRandom random = new SplittableRandom(config.seed());
        ChallengeSolution best = floor;
        Fraction bestValue = evaluator.objective(best);

        boolean[] inAisles = new boolean[instance.aisleCount];
        int[] activeAisles = new int[instance.aisleCount];
        int[] inactiveAisles = new int[instance.aisleCount];
        int activeCount = 0;
        int inactiveCount = 0;
        for (int aisle : best.aisles()) {
            inAisles[aisle] = true;
        }
        for (int aisle = 0; aisle < instance.aisleCount; aisle++) {
            if (inAisles[aisle]) {
                activeAisles[activeCount++] = aisle;
            } else {
                inactiveAisles[inactiveCount++] = aisle;
            }
        }

        long[] workStock = new long[instance.itemCount];
        long workStockTotal = rebuildStock(inAisles, workStock);

        int[] bestOrders = sortedOrderArray(best.orders());
        Scratch scratch = new Scratch(instance.itemCount, instance.orderCount);

        long stale = 0;
        for (long iteration = 0;
                iteration < config.phaseOneIterations()
                        && stale < config.phaseOneStagnation()
                        && hasTime.getAsBoolean();
                iteration++) {
            stale++;
            int move = random.nextInt(3);
            int removeAisle = -1;
            int addAisle = -1;
            if (move == 0) {
                if (inactiveCount == 0) {
                    continue;
                }
                addAisle = inactiveAisles[random.nextInt(inactiveCount)];
            } else if (move == 1) {
                if (activeCount <= 1) {
                    continue;
                }
                removeAisle = activeAisles[random.nextInt(activeCount)];
            } else {
                if (activeCount == 0 || inactiveCount == 0) {
                    continue;
                }
                removeAisle = activeAisles[random.nextInt(activeCount)];
                addAisle = inactiveAisles[random.nextInt(inactiveCount)];
            }

            if (removeAisle >= 0) {
                workStockTotal += adjustStock(workStock, removeAisle, -1);
                inAisles[removeAisle] = false;
            }
            if (addAisle >= 0) {
                workStockTotal += adjustStock(workStock, addAisle, 1);
                inAisles[addAisle] = true;
            }
            int candidateAisleCount = activeCount + (addAisle >= 0 ? 1 : 0) - (removeAisle >= 0 ? 1 : 0);

            long maxPossibleUnits = Math.min(instance.waveUpperBound, workStockTotal);
            if (maxPossibleUnits < instance.waveLowerBound
                    || maxPossibleUnits == 0
                    || new Fraction(maxPossibleUnits, candidateAisleCount).compareTo(bestValue) <= 0) {
                revertMove(workStock, inAisles, removeAisle, addAisle);
                workStockTotal = sumDeltaRevert(workStockTotal, removeAisle, addAisle);
                continue;
            }

            long pickedUnits = solveKnapsackWithRepair(workStock, bestOrders, scratch);
            if (pickedUnits < 0) {
                revertMove(workStock, inAisles, removeAisle, addAisle);
                workStockTotal = sumDeltaRevert(workStockTotal, removeAisle, addAisle);
                continue;
            }

            Set<Integer> prunedAisles = pruneUnusedAisles(inAisles, workStock, scratch);
            Fraction candidateValue = new Fraction(pickedUnits, prunedAisles.size());
            if (candidateValue.compareTo(bestValue) <= 0) {
                revertMove(workStock, inAisles, removeAisle, addAisle);
                workStockTotal = sumDeltaRevert(workStockTotal, removeAisle, addAisle);
                continue;
            }

            Set<Integer> pickedOrderSet = new TreeSet<>();
            for (int i = 0; i < scratch.bestPickedCount; i++) {
                pickedOrderSet.add(scratch.bestPicked[i]);
            }
            ChallengeSolution candidate = new ChallengeSolution(pickedOrderSet, prunedAisles);
            if (!evaluator.isFeasible(candidate)) {
                revertMove(workStock, inAisles, removeAisle, addAisle);
                workStockTotal = sumDeltaRevert(workStockTotal, removeAisle, addAisle);
                continue;
            }

            best = candidate;
            bestValue = candidateValue;
            bestOrders = Arrays.copyOf(scratch.bestPicked, scratch.bestPickedCount);
            Arrays.fill(inAisles, false);
            for (int aisle : prunedAisles) {
                inAisles[aisle] = true;
            }
            activeCount = 0;
            inactiveCount = 0;
            for (int aisle = 0; aisle < instance.aisleCount; aisle++) {
                if (inAisles[aisle]) {
                    activeAisles[activeCount++] = aisle;
                } else {
                    inactiveAisles[inactiveCount++] = aisle;
                }
            }
            Arrays.fill(workStock, 0);
            workStockTotal = rebuildStock(inAisles, workStock);
            checkpoint.accept(best);
            stale = 0;
        }
        return best;
    }

    /**
     * Solves the multidimensional knapsack with repair for the active stock vector.
     *
     * @return the highest feasible total units found (placed in {@code scratch.bestPicked}),
     *     or {@code -1} if no feasible wave was constructed
     */
    private long solveKnapsackWithRepair(long[] stock, int[] incumbentOrders, Scratch scratch) {
        int feasibleCount = collectFeasibleOrders(stock, scratch);
        if (feasibleCount == 0) {
            return -1;
        }

        scratch.bestPickedCount = 0;
        long bestUnits = -1;

        // Pass 1: keep compatible incumbent orders and greedily fill the remaining capacity.
        bestUnits = tryIncumbentRepairPass(stock, incumbentOrders, feasibleCount, scratch, bestUnits);

        // Pass 2: greedy descending by order units from scratch, with LB repair if needed.
        bestUnits = tryGreedyAndRepairPass(
                stock, scratch.feasibleOrders, feasibleCount, scratch, bestUnits, true);

        // Pass 3: on manageable feasible subsets, score by scarcity efficiency and apply 1-drop repair.
        if (feasibleCount <= DETAILED_REPAIR_FEASIBLE_LIMIT) {
            int effCount = sortByEfficiency(stock, feasibleCount, scratch);
            bestUnits = tryGreedyAndRepairPass(
                    stock, scratch.efficiencyOrders, effCount, scratch, bestUnits, false);
            if (scratch.bestPickedCount > 0) {
                bestUnits = tryOneDropRefillRepair(stock, effCount, scratch, bestUnits);
            }
        }

        // Pass 4: ascending greedy fallback when LB could not be satisfied by heavier orders.
        if (bestUnits < 0) {
            bestUnits = tryGreedyAndRepairPass(
                    stock, ordersByUnitsAsc, instance.orderCount, scratch, bestUnits, false);
        }

        return bestUnits;
    }

    private int collectFeasibleOrders(long[] stock, Scratch scratch) {
        int count = 0;
        for (int order : ordersByUnitsDesc) {
            if (instance.orderUnits[order] <= instance.waveUpperBound && fitsFromEmpty(order, stock)) {
                scratch.feasibleOrders[count++] = order;
            }
        }
        return count;
    }

    private long tryIncumbentRepairPass(
            long[] stock, int[] incumbentOrders, int feasibleCount, Scratch scratch, long bestUnits) {
        scratch.resetWork();
        long units = 0;
        for (int order : incumbentOrders) {
            if (units + instance.orderUnits[order] <= instance.waveUpperBound
                    && fits(order, stock, scratch.used)) {
                addOrder(order, scratch);
                units += instance.orderUnits[order];
            }
        }
        units = fillFromCandidates(stock, scratch.feasibleOrders, feasibleCount, scratch, units);
        if (isWaveFeasible(scratch.workPickedCount, units) && units > bestUnits) {
            scratch.saveBest();
            return units;
        }
        return bestUnits;
    }

    private long tryGreedyAndRepairPass(
            long[] stock,
            int[] candidates,
            int candidateCount,
            Scratch scratch,
            long bestUnits,
            boolean attemptDropRepair) {
        scratch.resetWork();
        long units = fillFromCandidates(stock, candidates, candidateCount, scratch, 0);
        if (isWaveFeasible(scratch.workPickedCount, units)) {
            if (units > bestUnits) {
                scratch.saveBest();
                return units;
            }
            return bestUnits;
        }
        if (!attemptDropRepair || scratch.workPickedCount == 0 || units >= instance.waveLowerBound) {
            return bestUnits;
        }
        // Repair a wave below waveLowerBound by dropping one blocking order at a time and refilling.
        int[] baseOrders = Arrays.copyOf(scratch.workPicked, scratch.workPickedCount);
        int attempts = Math.min(baseOrders.length, MAX_LB_REPAIR_ATTEMPTS);
        for (int dropIdx = 0; dropIdx < attempts; dropIdx++) {
            int dropped = baseOrders[dropIdx];
            scratch.resetWork();
            long repairedUnits = 0;
            for (int order : baseOrders) {
                if (order != dropped) {
                    addOrder(order, scratch);
                    repairedUnits += instance.orderUnits[order];
                }
            }
            for (int i = 0; i < candidateCount; i++) {
                int order = candidates[i];
                if (order == dropped || scratch.inWorkPicked[order]) {
                    continue;
                }
                if (repairedUnits + instance.orderUnits[order] <= instance.waveUpperBound
                        && fits(order, stock, scratch.used)) {
                    addOrder(order, scratch);
                    repairedUnits += instance.orderUnits[order];
                }
            }
            if (isWaveFeasible(scratch.workPickedCount, repairedUnits) && repairedUnits > bestUnits) {
                scratch.saveBest();
                bestUnits = repairedUnits;
            }
        }
        return bestUnits;
    }

    private long tryOneDropRefillRepair(
            long[] stock, int candidateCount, Scratch scratch, long bestUnits) {
        if (bestUnits == instance.waveUpperBound) {
            return bestUnits;
        }
        int[] snapshot = Arrays.copyOf(scratch.bestPicked, scratch.bestPickedCount);
        for (int dropped : snapshot) {
            scratch.resetWork();
            long units = 0;
            for (int order : snapshot) {
                if (order != dropped) {
                    addOrder(order, scratch);
                    units += instance.orderUnits[order];
                }
            }
            for (int i = 0; i < candidateCount; i++) {
                int order = scratch.efficiencyOrders[i];
                if (order == dropped || scratch.inWorkPicked[order]) {
                    continue;
                }
                if (units + instance.orderUnits[order] <= instance.waveUpperBound
                        && fits(order, stock, scratch.used)) {
                    addOrder(order, scratch);
                    units += instance.orderUnits[order];
                }
            }
            if (isWaveFeasible(scratch.workPickedCount, units) && units > bestUnits) {
                scratch.saveBest();
                bestUnits = units;
            }
        }
        return bestUnits;
    }

    private long fillFromCandidates(
            long[] stock, int[] candidates, int candidateCount, Scratch scratch, long units) {
        for (int i = 0; i < candidateCount; i++) {
            int order = candidates[i];
            if (scratch.inWorkPicked[order]) {
                continue;
            }
            long orderUnits = instance.orderUnits[order];
            if (units + orderUnits <= instance.waveUpperBound && fits(order, stock, scratch.used)) {
                addOrder(order, scratch);
                units += orderUnits;
            }
        }
        return units;
    }

    private int sortByEfficiency(long[] stock, int feasibleCount, Scratch scratch) {
        Integer[] boxed = new Integer[feasibleCount];
        for (int i = 0; i < feasibleCount; i++) {
            int order = scratch.feasibleOrders[i];
            boxed[i] = order;
            double weight = 0.0;
            for (int k = instance.orderStart[order]; k < instance.orderStart[order + 1]; k++) {
                weight += (double) instance.orderQuantity[k] / stock[instance.orderItem[k]];
            }
            scratch.efficiencyScore[order] = weight > 0.0 ? instance.orderUnits[order] / weight : 0.0;
        }
        Arrays.sort(boxed, (a, b) -> {
            int cmp = Double.compare(scratch.efficiencyScore[b], scratch.efficiencyScore[a]);
            return cmp != 0 ? cmp : Integer.compare(a, b);
        });
        for (int i = 0; i < feasibleCount; i++) {
            scratch.efficiencyOrders[i] = boxed[i];
        }
        return feasibleCount;
    }

    /** Removes redundant aisles, smallest stock first, while keeping at least one aisle. */
    private Set<Integer> pruneUnusedAisles(boolean[] inAisles, long[] stock, Scratch scratch) {
        long[] spare = scratch.spare;
        List<Integer> active = new ArrayList<>();
        for (int aisle = 0; aisle < instance.aisleCount; aisle++) {
            if (inAisles[aisle]) {
                active.add(aisle);
                for (int k = instance.aisleStart[aisle]; k < instance.aisleStart[aisle + 1]; k++) {
                    int item = instance.aisleItem[k];
                    spare[item] = stock[item];
                }
            }
        }
        for (int i = 0; i < scratch.bestPickedCount; i++) {
            int order = scratch.bestPicked[i];
            for (int k = instance.orderStart[order]; k < instance.orderStart[order + 1]; k++) {
                spare[instance.orderItem[k]] -= instance.orderQuantity[k];
            }
        }

        active.sort((a, b) -> {
            int cmp = Long.compare(aisleTotalUnits[a], aisleTotalUnits[b]);
            return cmp != 0 ? cmp : Integer.compare(a, b);
        });
        Set<Integer> kept = new TreeSet<>(active);
        for (int aisle : active) {
            if (kept.size() == 1) {
                break;
            }
            if (canRemoveAisle(aisle, spare)) {
                for (int k = instance.aisleStart[aisle]; k < instance.aisleStart[aisle + 1]; k++) {
                    spare[instance.aisleItem[k]] -= instance.aisleQuantity[k];
                }
                kept.remove(aisle);
            }
        }
        for (int aisle : active) {
            for (int k = instance.aisleStart[aisle]; k < instance.aisleStart[aisle + 1]; k++) {
                spare[instance.aisleItem[k]] = 0;
            }
        }
        return kept;
    }

    private boolean canRemoveAisle(int aisle, long[] spare) {
        for (int k = instance.aisleStart[aisle]; k < instance.aisleStart[aisle + 1]; k++) {
            if (spare[instance.aisleItem[k]] < instance.aisleQuantity[k]) {
                return false;
            }
        }
        return true;
    }

    private boolean isWaveFeasible(int orderCount, long units) {
        return orderCount > 0 && units >= instance.waveLowerBound && units <= instance.waveUpperBound;
    }

    private boolean fitsFromEmpty(int order, long[] stock) {
        for (int k = instance.orderStart[order]; k < instance.orderStart[order + 1]; k++) {
            if (stock[instance.orderItem[k]] < instance.orderQuantity[k]) {
                return false;
            }
        }
        return true;
    }

    private boolean fits(int order, long[] stock, long[] used) {
        for (int k = instance.orderStart[order]; k < instance.orderStart[order + 1]; k++) {
            int item = instance.orderItem[k];
            if (stock[item] - used[item] < instance.orderQuantity[k]) {
                return false;
            }
        }
        return true;
    }

    private void addOrder(int order, Scratch scratch) {
        scratch.inWorkPicked[order] = true;
        scratch.workPicked[scratch.workPickedCount++] = order;
        for (int k = instance.orderStart[order]; k < instance.orderStart[order + 1]; k++) {
            int item = instance.orderItem[k];
            if (scratch.used[item] == 0) {
                scratch.touchedItems[scratch.touchedCount++] = item;
            }
            scratch.used[item] += instance.orderQuantity[k];
        }
    }

    private long adjustStock(long[] stock, int aisle, int sign) {
        long delta = 0;
        for (int k = instance.aisleStart[aisle]; k < instance.aisleStart[aisle + 1]; k++) {
            long q = sign * (long) instance.aisleQuantity[k];
            stock[instance.aisleItem[k]] += q;
            delta += q;
        }
        return delta;
    }

    private void revertMove(long[] stock, boolean[] inAisles, int removeAisle, int addAisle) {
        if (addAisle >= 0) {
            adjustStock(stock, addAisle, -1);
            inAisles[addAisle] = false;
        }
        if (removeAisle >= 0) {
            adjustStock(stock, removeAisle, 1);
            inAisles[removeAisle] = true;
        }
    }

    private long sumDeltaRevert(long currentTotal, int removeAisle, int addAisle) {
        long total = currentTotal;
        if (addAisle >= 0) {
            total -= aisleTotalUnits[addAisle];
        }
        if (removeAisle >= 0) {
            total += aisleTotalUnits[removeAisle];
        }
        return total;
    }

    private long rebuildStock(boolean[] inAisles, long[] stock) {
        long total = 0;
        for (int aisle = 0; aisle < instance.aisleCount; aisle++) {
            if (inAisles[aisle]) {
                total += adjustStock(stock, aisle, 1);
            }
        }
        return total;
    }

    private int[] sortOrders(Comparator<Integer> comparator) {
        Integer[] indices = new Integer[instance.orderCount];
        for (int o = 0; o < instance.orderCount; o++) {
            indices[o] = o;
        }
        Arrays.sort(indices, comparator);
        int[] result = new int[instance.orderCount];
        for (int i = 0; i < instance.orderCount; i++) {
            result[i] = indices[i];
        }
        return result;
    }

    private static int[] sortedOrderArray(Set<Integer> orders) {
        int[] arr = new int[orders.size()];
        int i = 0;
        for (int order : new TreeSet<>(orders)) {
            arr[i++] = order;
        }
        return arr;
    }

    /** Pre-allocated buffers reused across iterations to avoid per-iteration allocations. */
    private static final class Scratch {
        final long[] used;
        final long[] spare;
        final int[] touchedItems;
        int touchedCount;

        final int[] feasibleOrders;
        final int[] efficiencyOrders;
        final double[] efficiencyScore;

        final boolean[] inWorkPicked;
        final int[] workPicked;
        int workPickedCount;

        final int[] bestPicked;
        int bestPickedCount;

        Scratch(int itemCount, int orderCount) {
            this.used = new long[itemCount];
            this.spare = new long[itemCount];
            this.touchedItems = new int[itemCount];
            this.feasibleOrders = new int[orderCount];
            this.efficiencyOrders = new int[orderCount];
            this.efficiencyScore = new double[orderCount];
            this.inWorkPicked = new boolean[orderCount];
            this.workPicked = new int[orderCount];
            this.bestPicked = new int[orderCount];
        }

        void resetWork() {
            for (int i = 0; i < touchedCount; i++) {
                used[touchedItems[i]] = 0;
            }
            touchedCount = 0;
            for (int i = 0; i < workPickedCount; i++) {
                inWorkPicked[workPicked[i]] = false;
            }
            workPickedCount = 0;
        }

        void saveBest() {
            System.arraycopy(workPicked, 0, bestPicked, 0, workPickedCount);
            bestPickedCount = workPickedCount;
        }
    }
}
