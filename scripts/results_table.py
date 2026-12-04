"""
Builds the results table of the official run against the best known objectives.

Responsibilities:
- Read the objective of each phase from the solver logs.
- Build one row per instance: objective by the official checker, best known,
  normalized ratio and the machine that ran it.
- Sum the raw and normalized objectives, overall and per phase.
- Read the versioned (a) × (b) experiment of ADR 0002, without running it again.
- Write the tables to `docs/resultados.md` and the full numbers to `docs/resultados.csv`.

Usage: python scripts/results_table.py  (from the repository root; see --help)
"""
from __future__ import annotations

import argparse
import csv
import os
import re
import sys
from dataclasses import dataclass

from validate_solutions import check

PHASE_LINE = re.compile(r"^(phase_one|phase_two): .*objective (\d+)/(\d+)")


def read_phase_objectives(log_path: str) -> tuple[float | None, float | None]:
    """Reads the objective each phase reached from a solver log.

    Args:
        log_path: Path of the `.log` the benchmark runner wrote for one instance.

    Returns:
        Objectives of phase 1 and phase 2, each None when the log has no line for it.
    """
    objectives: dict[str, float] = {}
    with open(log_path, encoding="utf-8", errors="replace") as handle:
        for line in handle:
            match = PHASE_LINE.match(line)
            if match:
                objectives[match.group(1)] = int(match.group(2)) / int(match.group(3))
    return objectives.get("phase_one"), objectives.get("phase_two")


@dataclass
class InstanceResult:
    """Result of one instance of the official run.

    Attributes:
        dataset: Dataset folder name (`a`, `b` or `x`).
        instance: Instance file name.
        machine: Machine that ran it, from `runs.csv` (empty when not recorded).
        objective: Objective by the official checker; 0 when infeasible or missing.
        best_known: Best known objective of the instance.
        normalized_ratio: Objective divided by the best known.
        phase_one: Objective phase 1 reached, from the log.
        phase_two: Objective phase 2 reached, from the log.
    """

    dataset: str
    instance: str
    machine: str
    objective: float
    best_known: float
    normalized_ratio: float
    phase_one: float | None
    phase_two: float | None


def read_machines(runs_csv: str) -> dict[tuple[str, str], str]:
    """Reads which machine ran each instance; the last run of an instance wins.

    Args:
        runs_csv: Path of the `runs.csv` the benchmark runner appends to.

    Returns:
        Machine by (dataset, instance file name).
    """
    machines: dict[tuple[str, str], str] = {}
    with open(runs_csv, newline="", encoding="utf-8") as handle:
        for run in csv.DictReader(handle):
            machines[(run["dataset"], os.path.basename(run["instance"]))] = run["machine"]
    return machines


def build_results(
    datasets_folder: str, solutions_folder: str, best_csv: str, runs_csv: str
) -> list[InstanceResult]:
    """Builds one result per instance listed in the best objectives CSV.

    Args:
        datasets_folder: Folder with one subfolder per dataset of instances.
        solutions_folder: Folder with one subfolder per dataset of solutions and logs.
        best_csv: Path of `best_objectives.csv`.
        runs_csv: Path of the `runs.csv` of the official run.

    Returns:
        Results in the order of the best objectives CSV.
    """
    machines = read_machines(runs_csv)
    results = []
    with open(best_csv, newline="", encoding="utf-8") as handle:
        for best in csv.DictReader(handle):
            dataset, instance = best["dataset"], best["instance"]
            solution = os.path.join(solutions_folder, dataset, instance)
            feasible, objective, _ = check(os.path.join(datasets_folder, dataset, instance), solution)
            objective = objective if feasible else 0.0
            best_known = float(best["best_objective"])
            log = os.path.splitext(solution)[0] + ".log"
            phase_one, phase_two = read_phase_objectives(log) if os.path.isfile(log) else (None, None)
            results.append(
                InstanceResult(
                    dataset=dataset,
                    instance=instance,
                    machine=machines.get((dataset, instance), ""),
                    objective=objective,
                    best_known=best_known,
                    normalized_ratio=objective / best_known,
                    phase_one=phase_one,
                    phase_two=phase_two,
                )
            )
    return results


@dataclass
class Summary:
    """Sums over all instances of the official run.

    Attributes:
        raw_sum: Sum of the objectives; dominated by the large instances of `b` and `x`.
        best_known_sum: Sum of the best known objectives.
        normalized_sum: Sum of the normalized ratios; each instance weighs the same.
        phase_one_normalized_sum: Sum of the phase 1 objectives over the best known.
        phase_two_normalized_sum: Sum of the phase 2 objectives over the best known.
    """

    raw_sum: float
    best_known_sum: float
    normalized_sum: float
    phase_one_normalized_sum: float
    phase_two_normalized_sum: float


def summarize(results: list[InstanceResult]) -> Summary:
    """Sums the objectives and ratios of all instances; a phase missing from a log counts as 0.

    Args:
        results: One result per instance.

    Returns:
        The raw and normalized sums.
    """
    return Summary(
        raw_sum=sum(r.objective for r in results),
        best_known_sum=sum(r.best_known for r in results),
        normalized_sum=sum(r.normalized_ratio for r in results),
        phase_one_normalized_sum=sum((r.phase_one or 0.0) / r.best_known for r in results),
        phase_two_normalized_sum=sum((r.phase_two or 0.0) / r.best_known for r in results),
    )


@dataclass
class RepresentationResult:
    """One instance of the phase 1 experiment of ADR 0002: aisles (a) × orders (b).

    Attributes:
        instance: Instance as `<dataset>/<file>`.
        aisles_ratio: Normalized ratio of representation (a), guided by aisles.
        orders_ratio: Normalized ratio of representation (b), guided by orders.
    """

    instance: str
    aisles_ratio: float
    orders_ratio: float


def read_representation_comparison(csv_path: str) -> list[RepresentationResult]:
    """Reads the versioned (a) × (b) experiment, without running it again.

    Args:
        csv_path: Path of `docs/experimentos/fase1-a-x-b.csv`.

    Returns:
        One result per instance of the experiment, in file order.
    """
    with open(csv_path, newline="", encoding="utf-8") as handle:
        lines = [line for line in handle if not line.startswith("#")]
    return [
        RepresentationResult(row["instance"], float(row["aisles_ratio"]), float(row["orders_ratio"]))
        for row in csv.DictReader(lines)
    ]


def format_number(value: float | None, decimals: int) -> str:
    """Formats a number with a decimal comma, as the docs of the project do.

    Args:
        value: Number to format; None prints a dash.
        decimals: Digits after the comma.

    Returns:
        The formatted number.
    """
    return "—" if value is None else f"{value:.{decimals}f}".replace(".", ",")


def short_name(dataset: str, instance: str) -> str:
    """Shortens `a`, `instance_0001.txt` to `a/0001`.

    Args:
        dataset: Dataset folder name.
        instance: Instance file name.

    Returns:
        The short label used in the tables.
    """
    return f"{dataset}/{instance.removeprefix('instance_').removesuffix('.txt')}"


def render_markdown(
    results: list[InstanceResult], summary: Summary, representations: list[RepresentationResult]
) -> str:
    """Renders the results tables in Markdown.

    Args:
        results: One result per instance of the official run.
        summary: Sums over those results.
        representations: The (a) × (b) experiment of ADR 0002.

    Returns:
        The Markdown document.
    """
    count = len(results)
    lines = [
        "# Resultados contra o melhor conhecido",
        "",
        "Gerado por `python scripts/results_table.py` a partir das soluções versionadas em",
        "`solucoes/`; não editar à mão. O objetivo é recalculado pelo `checker.py` oficial",
        "(solução infactível vale 0), o melhor conhecido vem de",
        "`best_solutions/best_objectives.csv` e as fases, dos `.log` da rodada. Os números",
        "completos estão em [`resultados.csv`](resultados.csv).",
        "",
        "## Resumo",
        "",
        "| | Valor |",
        "|---|---:|",
        f"| Soma normalizada (de {count}) | {format_number(summary.normalized_sum, 4)} |",
        f"| Soma bruta | {format_number(summary.raw_sum, 3)} |",
        f"| Soma bruta dos melhores conhecidos | {format_number(summary.best_known_sum, 3)} |",
        "",
        "A soma bruta é dominada pelas instâncias grandes de `b` e `x`; a normalizada dá peso",
        "igual a cada instância.",
        "",
        "## Por instância",
        "",
        "| Instância | Máquina | Objetivo | Melhor conhecido | Razão normalizada |",
        "|---|---|---:|---:|---:|",
    ]
    lines += [
        f"| {short_name(r.dataset, r.instance)} | {r.machine} | {format_number(r.objective, 3)} "
        f"| {format_number(r.best_known, 3)} | {format_number(r.normalized_ratio, 4)} |"
        for r in results
    ]
    lines += [
        "",
        "## Fase 1 × fase 2",
        "",
        "Objetivo ao fim de cada fase, na mesma rodada, e a razão de cada um sobre o melhor",
        "conhecido.",
        "",
        "| Instância | Fase 1 | Fase 2 | Razão fase 1 | Razão fase 2 |",
        "|---|---:|---:|---:|---:|",
    ]
    lines += [
        f"| {short_name(r.dataset, r.instance)} | {format_number(r.phase_one, 3)} "
        f"| {format_number(r.phase_two, 3)} "
        f"| {format_number(None if r.phase_one is None else r.phase_one / r.best_known, 4)} "
        f"| {format_number(None if r.phase_two is None else r.phase_two / r.best_known, 4)} |"
        for r in results
    ]
    lines += [
        f"| **Soma** | | | **{format_number(summary.phase_one_normalized_sum, 4)}** "
        f"| **{format_number(summary.phase_two_normalized_sum, 4)}** |",
        "",
        "## Fase 1: corredores (a) × pedidos (b)",
        "",
        "Lido de [`experimentos/fase1-a-x-b.csv`](experimentos/fase1-a-x-b.csv), sem rodar de",
        "novo: é o experimento que decidiu a representação no",
        "[ADR 0002](adr/0002-fase-1-guiada-por-corredores.md), com a fase 1 de antes dos",
        "reinícios e sem a fase 2.",
        "",
        "| Instância | Razão (a) | Razão (b) |",
        "|---|---:|---:|",
    ]
    lines += [
        f"| {c.instance.removesuffix('.txt').replace('instance_', '')} "
        f"| {format_number(c.aisles_ratio, 4)} | {format_number(c.orders_ratio, 4)} |"
        for c in representations
    ]
    lines += [
        f"| **Soma** | **{format_number(sum(c.aisles_ratio for c in representations), 4)}** "
        f"| **{format_number(sum(c.orders_ratio for c in representations), 4)}** |",
        "",
    ]
    return "\n".join(lines)


def write_csv(results: list[InstanceResult], csv_path: str) -> None:
    """Writes the full-precision numbers of each instance.

    Args:
        results: One result per instance.
        csv_path: Path of the CSV to write.
    """
    with open(csv_path, "w", newline="", encoding="utf-8") as handle:
        writer = csv.writer(handle)
        writer.writerow(
            ["instance", "machine", "objective", "best_known", "normalized_ratio", "phase_one", "phase_two"]
        )
        for r in results:
            writer.writerow([
                f"{r.dataset}/{r.instance}", r.machine, r.objective, r.best_known,
                r.normalized_ratio, "" if r.phase_one is None else r.phase_one,
                "" if r.phase_two is None else r.phase_two,
            ])


def main(argv: list[str]) -> int:
    """Builds the results tables of the official run and writes them.

    Args:
        argv: Command line arguments, without the program name.

    Returns:
        Process exit code: 0 on success.
    """
    parser = argparse.ArgumentParser(description="Results table against the best known objectives.")
    parser.add_argument("--datasets", default="datasets")
    parser.add_argument("--solutions", default="solucoes")
    parser.add_argument("--best", default="best_solutions/best_objectives.csv")
    parser.add_argument("--runs", default="solucoes/runs.csv")
    parser.add_argument("--representations", default="docs/experimentos/fase1-a-x-b.csv")
    parser.add_argument("--markdown", default="docs/resultados.md")
    parser.add_argument("--csv", default="docs/resultados.csv")
    args = parser.parse_args(argv)

    results = build_results(args.datasets, args.solutions, args.best, args.runs)
    summary = summarize(results)
    markdown = render_markdown(results, summary, read_representation_comparison(args.representations))
    with open(args.markdown, "w", encoding="utf-8", newline="\n") as handle:
        handle.write(markdown)
    write_csv(results, args.csv)
    print(f"normalized_sum={summary.normalized_sum} raw_sum={summary.raw_sum} instances={len(results)}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
