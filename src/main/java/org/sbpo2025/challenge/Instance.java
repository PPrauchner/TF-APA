package org.sbpo2025.challenge;

import java.util.List;
import java.util.Map;

/**
 * Indexed, read-only view of an instance. Orders and aisles are stored in compressed
 * sparse rows (flat arrays), which stays compact for up to 68k orders, 54k items and
 * 483 aisles.
 */
public final class Instance {
    public final int itemCount;
    public final int orderCount;
    public final int aisleCount;
    public final int waveLowerBound;
    public final int waveUpperBound;

    /** Row {@code o} spans {@code orderItem[orderStart[o] .. orderStart[o + 1])}. */
    public final int[] orderStart;
    public final int[] orderItem;
    public final int[] orderQuantity;
    /** Total units of each order. */
    public final long[] orderUnits;

    public final int[] aisleStart;
    public final int[] aisleItem;
    public final int[] aisleQuantity;

    private Instance(
            int itemCount, List<Map<Integer, Integer>> orders, List<Map<Integer, Integer>> aisles, int lb, int ub) {
        this.itemCount = itemCount;
        this.orderCount = orders.size();
        this.aisleCount = aisles.size();
        this.waveLowerBound = lb;
        this.waveUpperBound = ub;

        this.orderStart = new int[orderCount + 1];
        this.orderUnits = new long[orderCount];
        int[][] orderRows = flatten(orders, orderStart);
        this.orderItem = orderRows[0];
        this.orderQuantity = orderRows[1];
        for (int order = 0; order < orderCount; order++) {
            for (int k = orderStart[order]; k < orderStart[order + 1]; k++) {
                orderUnits[order] += orderQuantity[k];
            }
        }

        this.aisleStart = new int[aisleCount + 1];
        int[][] aisleRows = flatten(aisles, aisleStart);
        this.aisleItem = aisleRows[0];
        this.aisleQuantity = aisleRows[1];
    }

    /**
     * Builds the indexed instance from the maps the official skeleton reads.
     *
     * @param orders item to quantity map of each order
     * @param aisles item to quantity map of each aisle
     * @param itemCount number of distinct items
     * @param waveLowerBound minimum total units of a wave
     * @param waveUpperBound maximum total units of a wave
     * @return the indexed instance
     */
    public static Instance of(
            List<Map<Integer, Integer>> orders,
            List<Map<Integer, Integer>> aisles,
            int itemCount,
            int waveLowerBound,
            int waveUpperBound) {
        return new Instance(itemCount, orders, aisles, waveLowerBound, waveUpperBound);
    }

    private static int[][] flatten(List<Map<Integer, Integer>> rows, int[] start) {
        int total = 0;
        for (Map<Integer, Integer> row : rows) {
            total += row.size();
        }
        int[] items = new int[total];
        int[] quantities = new int[total];
        int position = 0;
        for (int index = 0; index < rows.size(); index++) {
            start[index] = position;
            for (Map.Entry<Integer, Integer> entry : rows.get(index).entrySet()) {
                items[position] = entry.getKey();
                quantities[position] = entry.getValue();
                position++;
            }
        }
        start[rows.size()] = position;
        return new int[][] {items, quantities};
    }
}
