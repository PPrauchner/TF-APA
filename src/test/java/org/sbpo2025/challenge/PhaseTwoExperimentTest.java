package org.sbpo2025.challenge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sbpo2025.challenge.PhaseTwoComparison.Row;

class PhaseTwoExperimentTest {

    private static final String TINY_INSTANCE = String.join("\n",
            "3 2 2",
            "1 0 2",
            "1 1 2",
            "2 0 1 1 1",
            "1 0 3",
            "2 0 3 1 3",
            "2 4",
            "");

    @TempDir
    Path folder;

    @Test
    void phaseTwoThatFindsNothingLeavesBothObjectivesEqual() throws IOException {
        Path instance = folder.resolve("instance_0001.txt");
        Files.writeString(instance, TINY_INSTANCE);

        List<Row> rows = PhaseTwoExperiment.run(
                List.of(new PhaseOneExperiment.Target("a/instance_0001.txt", instance)),
                Map.of("a/instance_0001.txt", 2.0), 60,
                (i, s, b, c, out) -> new PhaseTwo.Outcome(null, "nothing"));

        assertEquals(1, rows.size());
        Row row = rows.get(0);
        assertEquals("a/instance_0001.txt", row.instance());
        assertEquals(2.0, row.best(), 0);
        assertTrue(row.phaseOne() > 0, "phase one objective: " + row.phaseOne());
        assertEquals(row.phaseOne(), row.phaseTwo(), 0);
    }

    @Test
    void missingBestObjectiveNamesTheInstance() throws IOException {
        Path instance = folder.resolve("instance_0001.txt");
        Files.writeString(instance, TINY_INSTANCE);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> PhaseTwoExperiment.run(
                        List.of(new PhaseOneExperiment.Target("a/instance_0001.txt", instance)), Map.of(), 60,
                        (i, s, b, c, out) -> new PhaseTwo.Outcome(null, "nothing")));

        assertTrue(error.getMessage().contains("a/instance_0001.txt"), error.getMessage());
    }

    @Test
    void csvHasOneLinePerInstanceAndTheVerdictAtTheEnd() {
        List<Row> rows = List.of(new Row("a/i1", 10, 8, 9), new Row("b/i2", 100, 60, 70));

        String csv = PhaseTwoExperiment.toCsv(rows, PhaseTwoComparison.of(rows));

        List<String> lines = csv.lines().toList();
        assertEquals("instance,best,phase_one,phase_two,phase_one_ratio,phase_two_ratio", lines.get(0));
        assertEquals("a/i1,10.0,8.0,9.0,0.8,0.9", lines.get(1));
        assertEquals("b/i2,100.0,60.0,70.0,0.6,0.7", lines.get(2));
        assertTrue(lines.get(3).endsWith("improved=2 regression=false verdict=KEEP"), lines.get(3));
        assertFalse(csv.contains("\r"));
    }

    @Test
    void wrongArgumentsFailInsteadOfReturningQuietly() {
        assertThrows(IllegalArgumentException.class, () -> PhaseTwoExperiment.main(new String[0]));
    }
}
