package org.sbpo2025.challenge;

/**
 * A non-negative fraction compared exactly by cross multiplication, so objective values
 * (units / aisles) never go through floating point.
 *
 * @param numerator total units of the wave
 * @param denominator number of visited aisles (positive)
 */
public record Fraction(long numerator, long denominator) implements Comparable<Fraction> {

    /** Compares by 128-bit products, which cannot overflow for non-negative operands. */
    @Override
    public int compareTo(Fraction other) {
        long leftHigh = Math.multiplyHigh(numerator, other.denominator);
        long rightHigh = Math.multiplyHigh(other.numerator, denominator);
        if (leftHigh != rightHigh) {
            return Long.compare(leftHigh, rightHigh);
        }
        return Long.compareUnsigned(numerator * other.denominator, other.numerator * denominator);
    }
}
