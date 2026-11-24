package org.sbpo2025.challenge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.Test;

/** Parts of phase two that run without the OR-Tools native library. */
class DinkelbachSolverTest {

    @Test
    void defaultSeedIsPassedToCpSatUnchanged() {
        assertEquals((int) WaveConfig.DEFAULT_SEED, DinkelbachSolver.cpSatSeed(WaveConfig.DEFAULT_SEED));
    }

    @Test
    void highBitsOfTheSeedChangeTheCpSatSeed() {
        // A plain (int) cast maps both to the same CP-SAT seed.
        long low = 7L;
        long high = (1L << 32) | 7L;
        assertEquals((int) low, (int) high);
        assertNotEquals(DinkelbachSolver.cpSatSeed(low), DinkelbachSolver.cpSatSeed(high));
    }

    @Test
    void sameSeedAlwaysGivesTheSameCpSatSeed() {
        long seed = 9_876_543_210_123L;
        assertEquals(DinkelbachSolver.cpSatSeed(seed), DinkelbachSolver.cpSatSeed(seed));
    }
}
