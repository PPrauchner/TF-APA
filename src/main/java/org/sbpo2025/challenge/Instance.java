package org.sbpo2025.challenge;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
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
            int itemCount, int lb, int ub,
            int[] orderStart, int[] orderItem, int[] orderQuantity,
            int[] aisleStart, int[] aisleItem, int[] aisleQuantity) {
        this.itemCount = itemCount;
        this.orderCount = orderStart.length - 1;
        this.aisleCount = aisleStart.length - 1;
        this.waveLowerBound = lb;
        this.waveUpperBound = ub;
        this.orderStart = orderStart;
        this.orderItem = orderItem;
        this.orderQuantity = orderQuantity;
        this.aisleStart = aisleStart;
        this.aisleItem = aisleItem;
        this.aisleQuantity = aisleQuantity;

        this.orderUnits = new long[orderCount];
        for (int order = 0; order < orderCount; order++) {
            for (int k = orderStart[order]; k < orderStart[order + 1]; k++) {
                orderUnits[order] += orderQuantity[k];
            }
        }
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
        int[] orderStart = new int[orders.size() + 1];
        int[][] orderRows = flatten(orders, orderStart);
        int[] aisleStart = new int[aisles.size() + 1];
        int[][] aisleRows = flatten(aisles, aisleStart);
        return new Instance(itemCount, waveLowerBound, waveUpperBound,
                orderStart, orderRows[0], orderRows[1], aisleStart, aisleRows[0], aisleRows[1]);
    }

    /**
     * Writes the instance in a compact binary form, read back by {@link #readFrom}. Used to
     * hand the instance to the phase two child process.
     *
     * @param out destination
     * @throws IOException if writing fails
     */
    public void writeTo(DataOutputStream out) throws IOException {
        out.writeInt(itemCount);
        out.writeInt(waveLowerBound);
        out.writeInt(waveUpperBound);
        writeArray(out, orderStart);
        writeArray(out, orderItem);
        writeArray(out, orderQuantity);
        writeArray(out, aisleStart);
        writeArray(out, aisleItem);
        writeArray(out, aisleQuantity);
    }

    /**
     * Reads an instance written by {@link #writeTo}.
     *
     * @param in source
     * @return the instance
     * @throws IOException if reading fails
     */
    public static Instance readFrom(DataInputStream in) throws IOException {
        int itemCount = in.readInt();
        int lb = in.readInt();
        int ub = in.readInt();
        return new Instance(itemCount, lb, ub,
                readArray(in), readArray(in), readArray(in), readArray(in), readArray(in), readArray(in));
    }

    private static void writeArray(DataOutputStream out, int[] values) throws IOException {
        out.writeInt(values.length);
        for (int value : values) {
            out.writeInt(value);
        }
    }

    private static int[] readArray(DataInputStream in) throws IOException {
        int[] values = new int[in.readInt()];
        for (int k = 0; k < values.length; k++) {
            values[k] = in.readInt();
        }
        return values;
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
