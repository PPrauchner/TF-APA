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
import org.sbpo2025.challenge.PhaseOneComparison.Row;

class PhaseOneExperimentTest {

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
    void runsBothRepresentationsOnEachInstanceAndKeepsTheBestKnown() throws IOException {
        Path instance = folder.resolve("instance_0001.txt");
        Files.writeString(instance, TINY_INSTANCE);

        List<Row> rows = PhaseOneExperiment.run(
                List.of(new PhaseOneExperiment.Target("a/instance_0001.txt", instance)),
                Map.of("a/instance_0001.txt", 2.0), 50);

        assertEquals(1, rows.size());
        Row row = rows.get(0);
        assertEquals("a/instance_0001.txt", row.instance());
        assertEquals(2.0, row.best(), 0);
        assertTrue(row.aisles() > 0, "aisles objective: " + row.aisles());
        assertTrue(row.orders() > 0, "orders objective: " + row.orders());
    }

    @Test
    void csvHasOneLinePerInstanceAndTheVerdictAtTheEnd() {
        List<Row> rows = List.of(new Row("a/i1", 10, 9, 5), new Row("a/i2", 10, 9, 5));

        String csv = PhaseOneExperiment.toCsv(rows, PhaseOneComparison.of(rows));

        List<String> lines = csv.lines().toList();
        assertEquals("instance,best,aisles,orders,aisles_ratio,orders_ratio", lines.get(0));
        assertEquals("a/i1,10.0,9.0,5.0,0.9,0.5", lines.get(1));
        assertEquals("a/i2,10.0,9.0,5.0,0.9,0.5", lines.get(2));
        assertTrue(lines.get(3).startsWith("# normalized_aisles=1.8 normalized_orders=1.0"), lines.get(3));
        assertTrue(lines.get(3).endsWith("verdict=AISLES raw_regression=false"), lines.get(3));
    }

    @Test
    void missingBestObjectiveNamesTheInstance() throws IOException {
        Path instance = folder.resolve("instance_0001.txt");
        Files.writeString(instance, TINY_INSTANCE);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> PhaseOneExperiment.run(
                        List.of(new PhaseOneExperiment.Target("a/instance_0001.txt", instance)), Map.of(), 10));

        assertTrue(error.getMessage().contains("a/instance_0001.txt"), error.getMessage());
    }

    @Test
    void readBestSkipsBlankLines() throws IOException {
        Path csv = folder.resolve("best.csv");
        Files.writeString(csv, "dataset,instance,value\na,instance_0001.txt,2.0\n\n");

        assertEquals(Map.of("a/instance_0001.txt", 2.0), PhaseOneExperiment.readBest(csv));
    }

    @Test
    void wrongArgumentsFailInsteadOfReturningQuietly() {
        assertThrows(IllegalArgumentException.class, () -> PhaseOneExperiment.main(new String[0]));
    }

    @Test
    void csvUsesOnlyLineFeeds() {
        List<Row> rows = List.of(new Row("a/i1", 10, 9, 5));

        assertFalse(PhaseOneExperiment.toCsv(rows, PhaseOneComparison.of(rows)).contains("\r"));
    }

    @Test
    void runsWithExplicitStagnationBudget() throws IOException {
        Path instance = folder.resolve("instance_0001.txt");
        Files.writeString(instance, TINY_INSTANCE);

        List<Row> rows = PhaseOneExperiment.run(
                List.of(new PhaseOneExperiment.Target("a/instance_0001.txt", instance)),
                Map.of("a/instance_0001.txt", 2.0), 50, 10);

        assertEquals(1, rows.size());
        assertTrue(rows.get(0).aisles() > 0);
    }
}
