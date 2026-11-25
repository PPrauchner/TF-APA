package org.sbpo2025.challenge;

import java.util.Arrays;
import java.util.Comparator;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.TreeSet;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntBinaryOperator;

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

        SearchState state = new SearchState(instance.aisleCount, instance.itemCount);
        rebuildState(state, best.aisles());

        int[] bestOrders = sortedOrderArray(best.orders());
        Scratch scratch = new Scratch(instance.itemCount, instance.orderCount, instance.aisleCount);
        int[] applicableMoves = new int[3];

        long stale = 0;
        for (long iteration = 0;
                iteration < config.phaseOneIterations()
                        && stale < config.phaseOneStagnation()
                        && hasTime.getAsBoolean();
                iteration++) {
            int moveChoices = 0;
            if (state.inactiveCount > 0) {
                applicableMoves[moveChoices++] = 0;
            }
            if (state.activeCount > 1) {
                applicableMoves[moveChoices++] = 1;
            }
            if (state.activeCount > 0 && state.inactiveCount > 0) {
                applicableMoves[moveChoices++] = 2;
            }
            if (moveChoices == 0) {
                break;
            }

            stale++;
            int move = moveChoices == 1 ? applicableMoves[0] : applicableMoves[random.nextInt(moveChoices)];
            int removeAisle = -1;
            int addAisle = -1;
            if (move == 0) {
                addAisle = state.inactiveAisles[random.nextInt(state.inactiveCount)];
            } else if (move == 1) {
                removeAisle = state.activeAisles[random.nextInt(state.activeCount)];
            } else {
                removeAisle = state.activeAisles[random.nextInt(state.activeCount)];
                addAisle = state.inactiveAisles[random.nextInt(state.inactiveCount)];
            }

            if (removeAisle >= 0) {
                state.workStockTotal += adjustStock(state.workStock, removeAisle, -1);
                state.inAisles[removeAisle] = false;
            }
            if (addAisle >= 0) {
                state.workStockTotal += adjustStock(state.workStock, addAisle, 1);
                state.inAisles[addAisle] = true;
            }
            int candidateAisleCount = state.activeCount + (addAisle >= 0 ? 1 : 0) - (removeAisle >= 0 ? 1 : 0);

            ChallengeSolution candidate = evaluateCandidate(
                    state, candidateAisleCount, bestOrders, bestValue, evaluator, scratch);
            if (candidate == null) {
                revertMove(state, removeAisle, addAisle);
                continue;
            }

            best = candidate;
            bestValue = evaluator.objective(candidate);
            bestOrders = Arrays.copyOf(scratch.bestPicked, scratch.bestPickedCount);
            rebuildState(state, candidate.aisles());
            checkpoint.accept(best);
            stale = 0;
        }
        return best;
    }

    private ChallengeSolution evaluateCandidate(
            SearchState state,
            int candidateAisleCount,
            int[] bestOrders,
            Fraction bestValue,
            SolutionEvaluator evaluator,
            Scratch scratch) {
        long maxPossibleUnits = Math.min(instance.waveUpperBound, state.workStockTotal);
        if (maxPossibleUnits < instance.waveLowerBound
                || maxPossibleUnits == 0
                || new Fraction(maxPossibleUnits, candidateAisleCount).compareTo(bestValue) <= 0) {
            return null;
        }

        long pickedUnits = solveKnapsackWithRepair(state.workStock, bestOrders, scratch);
        if (pickedUnits < 0) {
            return null;
        }

        int keptAisleCount = pruneUnusedAisles(state.inAisles, state.workStock, scratch);
        Fraction candidateValue = new Fraction(pickedUnits, keptAisleCount);
        if (candidateValue.compareTo(bestValue) <= 0) {
            return null;
        }

        Set<Integer> prunedAisles = new TreeSet<>();
        for (int aisle = 0; aisle < instance.aisleCount; aisle++) {
            if (scratch.keptAisle[aisle]) {
                prunedAisles.add(aisle);
            }
        }
        Set<Integer> pickedOrderSet = new TreeSet<>();
        for (int i = 0; i < scratch.bestPickedCount; i++) {
            pickedOrderSet.add(scratch.bestPicked[i]);
        }
        ChallengeSolution candidate = new ChallengeSolution(pickedOrderSet, prunedAisles);
        return evaluator.isFeasible(candidate) ? candidate : null;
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
            sortByEfficiency(stock, feasibleCount, scratch);
            bestUnits = tryGreedyAndRepairPass(
                    stock, scratch.efficiencyOrders, feasibleCount, scratch, bestUnits, false);
            if (scratch.bestPickedCount > 0) {
                bestUnits = tryOneDropRefillRepair(stock, feasibleCount, scratch, bestUnits);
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
        units = fillFromCandidates(stock, scratch.feasibleOrders, feasibleCount, scratch, units, -1);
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
        long units = fillFromCandidates(stock, candidates, candidateCount, scratch, 0, -1);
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
        return repairByDroppingOne(
                stock, scratch.workPicked, scratch.workPickedCount, MAX_LB_REPAIR_ATTEMPTS,
                candidates, candidateCount, scratch, bestUnits);
    }

    private long tryOneDropRefillRepair(
            long[] stock, int candidateCount, Scratch scratch, long bestUnits) {
        if (bestUnits == instance.waveUpperBound) {
            return bestUnits;
        }
        return repairByDroppingOne(
                stock, scratch.bestPicked, scratch.bestPickedCount, scratch.bestPickedCount,
                scratch.efficiencyOrders, candidateCount, scratch, bestUnits);
    }

    private long repairByDroppingOne(
            long[] stock,
            int[] baseSource,
            int baseCount,
            int maxAttempts,
            int[] candidates,
            int candidateCount,
            Scratch scratch,
            long bestUnits) {
        System.arraycopy(baseSource, 0, scratch.repairBase, 0, baseCount);
        int attempts = Math.min(baseCount, maxAttempts);
        for (int dropIdx = 0; dropIdx < attempts; dropIdx++) {
            int dropped = scratch.repairBase[dropIdx];
            scratch.resetWork();
            long units = 0;
            for (int i = 0; i < baseCount; i++) {
                int order = scratch.repairBase[i];
                if (order != dropped) {
                    addOrder(order, scratch);
                    units += instance.orderUnits[order];
                }
            }
            units = fillFromCandidates(stock, candidates, candidateCount, scratch, units, dropped);
            if (isWaveFeasible(scratch.workPickedCount, units) && units > bestUnits) {
                scratch.saveBest();
                bestUnits = units;
            }
        }
        return bestUnits;
    }

    private long fillFromCandidates(
            long[] stock, int[] candidates, int candidateCount, Scratch scratch, long units, int excludedOrder) {
        for (int i = 0; i < candidateCount; i++) {
            int order = candidates[i];
            if (order == excludedOrder || scratch.inWorkPicked[order]) {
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

    private void sortByEfficiency(long[] stock, int feasibleCount, Scratch scratch) {
        for (int i = 0; i < feasibleCount; i++) {
            int order = scratch.feasibleOrders[i];
            scratch.efficiencyOrders[i] = order;
            double weight = 0.0;
            for (int k = instance.orderStart[order]; k < instance.orderStart[order + 1]; k++) {
                weight += (double) instance.orderQuantity[k] / stock[instance.orderItem[k]];
            }
            scratch.efficiencyScore[order] = weight > 0.0 ? instance.orderUnits[order] / weight : 0.0;
        }
        mergeSort(scratch.efficiencyOrders, scratch.sortTemp, 0, feasibleCount, (a, b) -> {
            int cmp = Double.compare(scratch.efficiencyScore[b], scratch.efficiencyScore[a]);
            return cmp != 0 ? cmp : Integer.compare(a, b);
        });
    }

    /**
     * Removes redundant aisles, smallest stock first, while keeping at least one aisle.
     *
     * @return the number of retained aisles (marked {@code true} in {@code scratch.keptAisle})
     */
    private int pruneUnusedAisles(boolean[] inAisles, long[] stock, Scratch scratch) {
        long[] spare = scratch.spare;
        int activeCount = 0;
        for (int aisle = 0; aisle < instance.aisleCount; aisle++) {
            if (inAisles[aisle]) {
                scratch.pruneAisles[activeCount++] = aisle;
                scratch.keptAisle[aisle] = true;
                for (int k = instance.aisleStart[aisle]; k < instance.aisleStart[aisle + 1]; k++) {
                    int item = instance.aisleItem[k];
                    spare[item] = stock[item];
                }
            } else {
                scratch.keptAisle[aisle] = false;
            }
        }
        for (int i = 0; i < scratch.bestPickedCount; i++) {
            int order = scratch.bestPicked[i];
            for (int k = instance.orderStart[order]; k < instance.orderStart[order + 1]; k++) {
                spare[instance.orderItem[k]] -= instance.orderQuantity[k];
            }
        }

        mergeSort(scratch.pruneAisles, scratch.sortTemp, 0, activeCount, (a, b) -> {
            int cmp = Long.compare(aisleTotalUnits[a], aisleTotalUnits[b]);
            return cmp != 0 ? cmp : Integer.compare(a, b);
        });

        int keptCount = activeCount;
        for (int i = 0; i < activeCount; i++) {
            if (keptCount == 1) {
                break;
            }
            int aisle = scratch.pruneAisles[i];
            if (canRemoveAisle(aisle, spare)) {
                for (int k = instance.aisleStart[aisle]; k < instance.aisleStart[aisle + 1]; k++) {
                    spare[instance.aisleItem[k]] -= instance.aisleQuantity[k];
                }
                scratch.keptAisle[aisle] = false;
                keptCount--;
            }
        }
        for (int i = 0; i < activeCount; i++) {
            int aisle = scratch.pruneAisles[i];
            for (int k = instance.aisleStart[aisle]; k < instance.aisleStart[aisle + 1]; k++) {
                spare[instance.aisleItem[k]] = 0;
            }
        }
        return keptCount;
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

    private void revertMove(SearchState state, int removeAisle, int addAisle) {
        if (addAisle >= 0) {
            state.workStockTotal += adjustStock(state.workStock, addAisle, -1);
            state.inAisles[addAisle] = false;
        }
        if (removeAisle >= 0) {
            state.workStockTotal += adjustStock(state.workStock, removeAisle, 1);
            state.inAisles[removeAisle] = true;
        }
    }

    private void rebuildState(SearchState state, Set<Integer> selectedAisles) {
        Arrays.fill(state.inAisles, false);
        for (int aisle : selectedAisles) {
            state.inAisles[aisle] = true;
        }
        state.activeCount = 0;
        state.inactiveCount = 0;
        Arrays.fill(state.workStock, 0);
        state.workStockTotal = 0;
        for (int aisle = 0; aisle < instance.aisleCount; aisle++) {
            if (state.inAisles[aisle]) {
                state.activeAisles[state.activeCount++] = aisle;
                state.workStockTotal += adjustStock(state.workStock, aisle, 1);
            } else {
                state.inactiveAisles[state.inactiveCount++] = aisle;
            }
        }
    }

    private static void mergeSort(int[] arr, int[] temp, int left, int right, IntBinaryOperator comparator) {
        if (right - left <= 1) {
            return;
        }
        int mid = (left + right) >>> 1;
        mergeSort(arr, temp, left, mid, comparator);
        mergeSort(arr, temp, mid, right, comparator);
        System.arraycopy(arr, left, temp, left, right - left);
        int i = left;
        int j = mid;
        int k = left;
        while (i < mid && j < right) {
            if (comparator.applyAsInt(temp[i], temp[j]) <= 0) {
                arr[k++] = temp[i++];
            } else {
                arr[k++] = temp[j++];
            }
        }
        while (i < mid) {
            arr[k++] = temp[i++];
        }
        while (j < right) {
            arr[k++] = temp[j++];
        }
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

    /** Active/inactive aisle partition and cumulative stock vector of the current incumbent. */
    private static final class SearchState {
        final boolean[] inAisles;
        final int[] activeAisles;
        final int[] inactiveAisles;
        final long[] workStock;
        int activeCount;
        int inactiveCount;
        long workStockTotal;

        SearchState(int aisleCount, int itemCount) {
            this.inAisles = new boolean[aisleCount];
            this.activeAisles = new int[aisleCount];
            this.inactiveAisles = new int[aisleCount];
            this.workStock = new long[itemCount];
        }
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
        final int[] repairBase;
        final int[] sortTemp;
        final int[] pruneAisles;
        final boolean[] keptAisle;

        final boolean[] inWorkPicked;
        final int[] workPicked;
        int workPickedCount;

        final int[] bestPicked;
        int bestPickedCount;

        Scratch(int itemCount, int orderCount, int aisleCount) {
            this.used = new long[itemCount];
            this.spare = new long[itemCount];
            this.touchedItems = new int[itemCount];
            this.feasibleOrders = new int[orderCount];
            this.efficiencyOrders = new int[orderCount];
            this.efficiencyScore = new double[orderCount];
            this.repairBase = new int[orderCount];
            this.sortTemp = new int[Math.max(orderCount, aisleCount)];
            this.pruneAisles = new int[aisleCount];
            this.keptAisle = new boolean[aisleCount];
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
