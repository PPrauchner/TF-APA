"""
Tests for scripts/results_table.py, the results table against the best known.

Responsibilities:
- Check the phase objectives read from a solver log.
- Check the normalized ratios and the raw and normalized sums of the table.

Usage: python -m unittest discover -s tests
"""
from __future__ import annotations

import csv
import os
import sys
import tempfile
import unittest

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "scripts"))
import results_table  # noqa: E402

LOG_EXCERPT = """--- solver output ---
greedy_floor: 44 ms, objective 4395/125 (35.16)
phase_one: 610 ms, objective 3206/20 (160.3)
phase_two_child: improved to 3209/20 (160.45)
phase_two_status: improved (child exit 0)
phase_two: 437818 ms, objective 1423/8 (177.875)
termination: completed
"""


def write_file(folder: str, name: str, content: str) -> str:
    """Writes a text file inside a folder, creating subfolders.

    Args:
        folder: Base folder.
        name: Relative path of the file.
        content: Text to write.

    Returns:
        The full path of the written file.
    """
    path = os.path.join(folder, name)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as handle:
        handle.write(content)
    return path


class ReadPhaseObjectivesTest(unittest.TestCase):
    def test_reads_phase_one_and_phase_two_objectives_from_log(self) -> None:
        with tempfile.TemporaryDirectory() as folder:
            log = write_file(folder, "instance_0005.log", LOG_EXCERPT)

            phase_one, phase_two = results_table.read_phase_objectives(log)

        self.assertAlmostEqual(phase_one, 160.3)
        self.assertAlmostEqual(phase_two, 177.875)


# One order with 2 units of item 0, one aisle with 5 units of it, wave bounds 1..10.
TINY_INSTANCE = "1 1 1\n1 0 2\n1 0 5\n1 10\n"
# Picks the order and the aisle: objective 2 units / 1 aisle = 2.0.
TINY_SOLUTION = "1\n0\n1\n0\n"
RUNS_HEADER = "started_at,dataset,instance,machine,commit,status,exit_code,seconds,solution,log\n"


def write_run(folder: str, solution: str) -> tuple[str, str, str, str]:
    """Writes a one-instance official run: dataset, solution, log, best known, runs.

    Args:
        folder: Base folder of the fake repository.
        solution: Content of the solution file of `a/instance_0001.txt`.

    Returns:
        Datasets folder, solutions folder, best objectives CSV and runs CSV.
    """
    write_file(folder, "datasets/a/instance_0001.txt", TINY_INSTANCE)
    write_file(folder, "solucoes/a/instance_0001.txt", solution)
    write_file(folder, "solucoes/a/instance_0001.log", LOG_EXCERPT)
    best = write_file(folder, "best.csv", "dataset,instance,best_objective\na,instance_0001.txt,4.0\n")
    runs = write_file(
        folder,
        "solucoes/runs.csv",
        RUNS_HEADER + "t,a,datasets/a/instance_0001.txt,LOQ,abc,ok,0,1.0,"
        "solucoes/a/instance_0001.txt,solucoes/a/instance_0001.log\n",
    )
    return os.path.join(folder, "datasets"), os.path.join(folder, "solucoes"), best, runs


class BuildResultsTest(unittest.TestCase):
    def test_row_has_checker_objective_best_known_ratio_and_machine(self) -> None:
        with tempfile.TemporaryDirectory() as folder:
            datasets, solutions, best, runs = write_run(folder, TINY_SOLUTION)

            [row] = results_table.build_results(datasets, solutions, best, runs)

        self.assertEqual((row.dataset, row.instance, row.machine), ("a", "instance_0001.txt", "LOQ"))
        self.assertAlmostEqual(row.objective, 2.0)
        self.assertAlmostEqual(row.best_known, 4.0)
        self.assertAlmostEqual(row.normalized_ratio, 0.5)
        self.assertAlmostEqual(row.phase_one, 160.3)
        self.assertAlmostEqual(row.phase_two, 177.875)

    def test_infeasible_solution_counts_as_zero(self) -> None:
        with tempfile.TemporaryDirectory() as folder:
            # Picks the order but no aisle: its units are not available.
            datasets, solutions, best, runs = write_run(folder, "1\n0\n0\n")

            [row] = results_table.build_results(datasets, solutions, best, runs)

        self.assertEqual(row.objective, 0.0)
        self.assertEqual(row.normalized_ratio, 0.0)


def result(objective: float, best_known: float, phase_one: float, phase_two: float) -> results_table.InstanceResult:
    """Builds an instance result with only the numbers the sums use.

    Args:
        objective: Final objective.
        best_known: Best known objective.
        phase_one: Phase 1 objective.
        phase_two: Phase 2 objective.

    Returns:
        The result, with placeholder dataset, instance and machine.
    """
    return results_table.InstanceResult(
        "a", "i.txt", "m", objective, best_known, objective / best_known, phase_one, phase_two
    )


class SummarizeTest(unittest.TestCase):
    def test_sums_raw_and_normalized_objectives_and_each_phase(self) -> None:
        results = [result(2.0, 4.0, 1.0, 2.0), result(30.0, 30.0, 15.0, 30.0)]

        summary = results_table.summarize(results)

        self.assertAlmostEqual(summary.raw_sum, 32.0)
        self.assertAlmostEqual(summary.best_known_sum, 34.0)
        self.assertAlmostEqual(summary.normalized_sum, 1.5)
        self.assertAlmostEqual(summary.phase_one_normalized_sum, 0.75)
        self.assertAlmostEqual(summary.phase_two_normalized_sum, 1.5)


class ReadRepresentationComparisonTest(unittest.TestCase):
    def test_reads_ratios_per_instance_and_skips_the_summary_comment(self) -> None:
        with tempfile.TemporaryDirectory() as folder:
            path = write_file(
                folder,
                "fase1-a-x-b.csv",
                "instance,best,aisles,orders,aisles_ratio,orders_ratio\n"
                "a/instance_0001.txt,15.0,15.0,9.2,1.0,0.6133\n"
                "x/instance_0014.txt,1633.6,186.3,48.5,0.114,0.0297\n"
                "# normalized_aisles=1.114 verdict=AISLES\n",
            )

            comparison = results_table.read_representation_comparison(path)

        self.assertEqual([c.instance for c in comparison], ["a/instance_0001.txt", "x/instance_0014.txt"])
        self.assertAlmostEqual(comparison[1].aisles_ratio, 0.114)
        self.assertAlmostEqual(comparison[1].orders_ratio, 0.0297)


class MainTest(unittest.TestCase):
    def test_writes_markdown_and_csv_with_the_instance_and_the_sums(self) -> None:
        with tempfile.TemporaryDirectory() as folder:
            datasets, solutions, best, runs = write_run(folder, TINY_SOLUTION)
            representations = write_file(
                folder,
                "axb.csv",
                "instance,best,aisles,orders,aisles_ratio,orders_ratio\na/instance_0001.txt,4.0,4.0,2.0,1.0,0.5\n",
            )
            markdown_path = os.path.join(folder, "resultados.md")
            csv_path = os.path.join(folder, "resultados.csv")

            exit_code = results_table.main([
                "--datasets", datasets, "--solutions", solutions, "--best", best,
                "--runs", runs, "--representations", representations,
                "--markdown", markdown_path, "--csv", csv_path,
            ])

            with open(markdown_path, encoding="utf-8") as handle:
                markdown = handle.read()
            with open(csv_path, newline="", encoding="utf-8") as handle:
                rows = list(csv.DictReader(handle))

        self.assertEqual(exit_code, 0)
        self.assertIn("| a/0001 | LOQ | 2,000 | 4,000 | 0,5000 |", markdown)
        self.assertIn("Soma normalizada", markdown)
        self.assertIn("Soma bruta", markdown)
        self.assertEqual(rows[0]["instance"], "a/instance_0001.txt")
        self.assertAlmostEqual(float(rows[0]["normalized_ratio"]), 0.5)
        self.assertAlmostEqual(float(rows[0]["phase_two"]), 177.875)


if __name__ == "__main__":
    unittest.main()
