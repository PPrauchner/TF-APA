package org.sbpo2025.challenge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class RunBudgetTest {

    @Test
    void measuresFromProcessStartNotFromConstruction() {
        AtomicLong now = new AtomicLong(10_000);
        RunBudget budget = new RunBudget(now::get, 4_000, 20_000, 5_000);

        assertEquals(6_000, budget.elapsedMillis());
        assertEquals(9_000, budget.usableMillis());
    }

    @Test
    void nothingNewStartsInTheReserve() {
        AtomicLong now = new AtomicLong(0);
        RunBudget budget = new RunBudget(now::get, 0, 20_000, 5_000);

        now.set(14_999);
        assertTrue(budget.canStartNew());
        now.set(15_000);
        assertFalse(budget.canStartNew());
        assertEquals(0, budget.usableMillis());
    }

    @Test
    void shortLimitIsRespectedByARealClock() throws InterruptedException {
        RunBudget budget = new RunBudget(System::currentTimeMillis, System.currentTimeMillis(), 300, 100);

        assertTrue(budget.canStartNew());
        Thread.sleep(250);
        assertFalse(budget.canStartNew());
    }
}
