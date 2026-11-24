"""
Validates every solution in a folder against the official checker.

Responsibilities:
- Check each solution file `X.txt` against the instance `X.txt` of the instances
  folder (the naming `run_challenge.py` produces).
- List the infeasible solutions and the instances with no solution file; exit code 0
  when all are feasible, 1 otherwise.

Usage: python scripts/validate_solutions.py <instances_folder> <solutions_folder>
"""
from __future__ import annotations

import os
import sys

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
from checker import WaveOrderPicking  # noqa: E402


def check(instance_path: str, solution_path: str) -> tuple[bool, float | None, str | None]:
    """Checks one solution file with the official checker.

    Args:
        instance_path: Path of the instance file.
        solution_path: Path of the solution file.

    Returns:
        Tuple of feasibility, objective value (None when infeasible) and the
        reason it failed (None when feasible).
    """
    if not os.path.isfile(instance_path):
        return False, None, "instance not found"
    try:
        problem = WaveOrderPicking()
        problem.read_input(instance_path)
        orders, aisles = problem.read_output(solution_path)
        if not problem.is_solution_feasible(orders, aisles):
            return False, None, "infeasible"
        return True, problem.compute_objective_function(orders, aisles), None
    except (ValueError, IndexError, KeyError, OSError) as error:
        return False, None, f"unreadable or invalid output ({error!r})"


def main(argv: list[str]) -> int:
    """Validates all solutions of a folder and prints the infeasible ones.

    Args:
        argv: Command line, program name first.

    Returns:
        Process exit code: 0 all feasible, 1 some infeasible, 2 bad usage.
    """
    if len(argv) != 3:
        print("Usage: python scripts/validate_solutions.py <instances_folder> <solutions_folder>")
        return 2
    instances_folder, solutions_folder = argv[1], argv[2]
    solution_names = {n for n in os.listdir(solutions_folder) if n.endswith(".txt")}
    instance_names = {n for n in os.listdir(instances_folder) if n.endswith(".txt")}
    names = sorted(solution_names | instance_names)
    infeasible = []
    for name in names:
        if name not in solution_names:
            print(f"MISSING    {name}  no solution file")
            infeasible.append(name)
            continue
        feasible, objective, reason = check(
            os.path.join(instances_folder, name), os.path.join(solutions_folder, name)
        )
        if feasible:
            print(f"OK         {name}  {objective}")
        else:
            print(f"INFEASIBLE {name}  {reason}")
            infeasible.append(name)
    print(f"{len(names) - len(infeasible)}/{len(names)} feasible")
    if infeasible:
        print("Infeasible or missing solutions:")
        for name in infeasible:
            print(f"  {name}")
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
