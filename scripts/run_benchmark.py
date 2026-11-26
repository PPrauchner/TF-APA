"""
Runs the official benchmark on one machine, one instance at a time.

Responsibilities:
- Run a chosen list of instances in sequence, each with a hard limit of 605 s, so a
  machine never has two solvers competing for its cores.
- Write every solution to `solucoes/{a,b,x}/<instance>.txt`, keeping the dataset folder
  because the instance names repeat across `a`, `b` and `x`.
- Record, for each instance, the machine, the commit hash and the solver log, and append
  one row per run to `solucoes/runs.csv`.

Splitting the 50 instances between machines is `--shard k/n`: every machine runs the same
command with its own `k`, on the same commit. The conditions each machine has to meet, and
the rest of the procedure, are in `docs/benchmark.md`.

Usage:
  python scripts/run_benchmark.py --shard 1/3
  python scripts/run_benchmark.py --datasets a
  python scripts/run_benchmark.py --instances datasets/a/instance_0001.txt
  python scripts/run_benchmark.py --datasets b --dry-run
"""
from __future__ import annotations

import argparse
import csv
import os
import platform
import signal
import socket
import subprocess
import sys
import time
from datetime import datetime, timezone

DATASETS = ("a", "b", "x")
MAX_SECONDS = 605
DEFAULT_JAR = os.path.join("target", "ChallengeSBPO2025-1.0.jar")
DEFAULT_XMX = "12g"
RUNS_CSV = "runs.csv"
CSV_COLUMNS = (
    "started_at",
    "dataset",
    "instance",
    "machine",
    "commit",
    "status",
    "exit_code",
    "seconds",
    "solution",
    "log",
)


def repo_root() -> str:
    """Returns the repository root, the folder that holds `datasets/` and `pom.xml`."""
    return os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def display_path(root: str, path: str) -> str:
    """Returns the path as written in the log and the CSV, relative to the root when it is
    inside it.

    Args:
        root: Repository root.
        path: Absolute path to show.

    Returns:
        A path relative to the root, or the absolute one when it lies outside.
    """
    relative = os.path.relpath(path, root).replace(os.sep, "/")
    return path.replace(os.sep, "/") if relative.startswith("..") else relative


def commit_hash(root: str, ignored: str = "") -> str:
    """Reads the commit being run, marking a dirty working tree.

    The runner runs inside the clone, so git is the right source here. The solver itself
    must not depend on it at run time.

    Args:
        root: Repository root.
        ignored: Path, relative to the root, left out of the dirty check. The output folder
            goes here: the first instance writes into it, and that must not turn every later
            run of the same benchmark into `-dirty`.

    Returns:
        Short hash, with the `-dirty` suffix when there are uncommitted changes, or
        `unknown` when git is unavailable.
    """
    try:
        head = subprocess.run(
            ["git", "rev-parse", "--short", "HEAD"],
            cwd=root,
            stdout=subprocess.PIPE,
            stderr=subprocess.DEVNULL,
            text=True,
            timeout=30,
            check=False,
        )
        if head.returncode != 0 or not head.stdout.strip():
            return "unknown"
        dirty_check = ["git", "status", "--porcelain"]
        if ignored:
            dirty_check.extend(["--", ".", ":(exclude)" + ignored])
        status = subprocess.run(
            dirty_check,
            cwd=root,
            stdout=subprocess.PIPE,
            stderr=subprocess.DEVNULL,
            text=True,
            timeout=30,
            check=False,
        )
        dirty = "-dirty" if status.returncode == 0 and status.stdout.strip() else ""
        return head.stdout.strip() + dirty
    except (OSError, subprocess.SubprocessError):
        return "unknown"


def dataset_of(root: str, instance: str) -> str:
    """Returns the dataset folder (`a`, `b` or `x`) an instance file belongs to.

    Args:
        root: Repository root.
        instance: Path of the instance file.

    Returns:
        Name of the dataset folder.

    Raises:
        ValueError: When the file does not sit in one of the official dataset folders,
            which is what decides where its solution goes.
    """
    folder = os.path.basename(os.path.dirname(os.path.abspath(os.path.join(root, instance))))
    if folder not in DATASETS:
        raise ValueError(
            "instance must sit in datasets/a, datasets/b or datasets/x, got: " + instance
        )
    return folder


def select_instances(
    root: str, datasets: list[str], explicit: list[str], shard: str | None
) -> list[str]:
    """Builds the ordered list of instances this machine runs.

    Args:
        root: Repository root.
        datasets: Dataset folders to take whole, when no explicit list is given.
        explicit: Instance files named on the command line, which win over `datasets`.
        shard: `k/n`, taking every n-th instance starting at the k-th, so the datasets
            stay mixed and the machines get comparable work.

    Returns:
        Paths relative to the repository root, sorted by dataset and name.

    Raises:
        ValueError: On an unknown dataset, a missing file or a malformed shard.
    """
    instances = []
    if explicit:
        for instance in explicit:
            path = os.path.relpath(os.path.abspath(instance), root).replace(os.sep, "/")
            if not os.path.isfile(os.path.join(root, path)):
                raise ValueError("instance file not found: " + instance)
            dataset_of(root, path)
            instances.append(path)
    else:
        for dataset in datasets:
            if dataset not in DATASETS:
                raise ValueError("unknown dataset: " + dataset)
            folder = os.path.join(root, "datasets", dataset)
            names = sorted(n for n in os.listdir(folder) if n.endswith(".txt"))
            instances.extend("datasets/" + dataset + "/" + name for name in names)
    if shard is None:
        return instances
    parts = shard.split("/")
    if len(parts) != 2 or not all(part.strip().isdigit() for part in parts):
        raise ValueError("--shard takes k/n, for example 1/3, got: " + shard)
    index, total = int(parts[0]), int(parts[1])
    if total < 1 or index < 1 or index > total:
        raise ValueError("--shard needs 1 <= k <= n and n >= 1, got: " + shard)
    return instances[index - 1 :: total]


def kill_tree(process: subprocess.Popen) -> None:
    """Kills the solver and whatever it started, phase two's child JVM included.

    Args:
        process: The solver process, started in its own process group or session.
    """
    if platform.system() == "Windows":
        subprocess.run(
            ["taskkill", "/T", "/F", "/PID", str(process.pid)],
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
            check=False,
        )
    else:
        try:
            os.killpg(os.getpgid(process.pid), signal.SIGKILL)
        except OSError:
            process.kill()
    try:
        process.wait(timeout=30)
    except subprocess.TimeoutExpired:
        process.kill()


def solver_command(args: argparse.Namespace, instance: str, solution: str) -> list[str]:
    """Builds the command line of one solver run.

    Args:
        args: Parsed command line.
        instance: Instance path, relative to the repository root.
        solution: Where the solver writes the solution.

    Returns:
        The command, in the official argument order: instance first, output second.
    """
    command = [args.java, "-Xmx" + args.xmx]
    if args.java_library_path:
        command.append("-Djava.library.path=" + args.java_library_path)
    command.extend(args.java_opts)
    command.extend(["-jar", args.jar, instance, solution])
    return command


def run_one(args: argparse.Namespace, root: str, instance: str, machine: str, commit: str) -> dict:
    """Runs one instance to completion, to the time limit, or to its failure.

    The solver writes each improving solution as soon as it finds one, so a run cut by the
    limit still leaves the best solution it had on disk. That is why a timeout is recorded
    and the benchmark carries on, instead of stopping the machine.

    Args:
        args: Parsed command line.
        root: Repository root.
        instance: Instance path, relative to the repository root.
        machine: Name recorded for this machine.
        commit: Commit hash recorded for this run.

    Returns:
        One row for `runs.csv`.
    """
    dataset = dataset_of(root, instance)
    name = os.path.splitext(os.path.basename(instance))[0]
    out_folder = os.path.join(args.out, dataset)
    os.makedirs(out_folder, exist_ok=True)
    solution = os.path.join(out_folder, name + ".txt")
    log_path = os.path.join(out_folder, name + ".log")
    command = solver_command(args, instance, solution)
    started_at = datetime.now(timezone.utc).replace(microsecond=0).isoformat()
    # A solution left by an earlier run must not pass for this one: without this, a solver
    # that dies before writing still looks like it produced a solution.
    if os.path.isfile(solution):
        os.remove(solution)

    print("  " + " ".join(command), flush=True)
    started = time.monotonic()
    with open(log_path, "w", encoding="utf-8") as log:
        log.write("instance: " + instance + "\n")
        log.write("machine: " + machine + "\n")
        log.write("commit: " + commit + "\n")
        log.write("java: " + args.java + "\n")
        log.write("jar: " + args.jar + "\n")
        log.write("command: " + " ".join(command) + "\n")
        log.write("time_limit_seconds: " + str(args.timeout) + "\n")
        log.write("started_at: " + started_at + "\n")
        log.write("--- solver output ---\n")
        log.flush()
        if platform.system() == "Windows":
            extra = {"creationflags": subprocess.CREATE_NEW_PROCESS_GROUP}
        else:
            extra = {"start_new_session": True}
        process = subprocess.Popen(
            command, cwd=root, stdout=log, stderr=subprocess.STDOUT, **extra
        )
        try:
            exit_code = process.wait(timeout=args.timeout)
            status = "ok" if exit_code == 0 else "failed"
        except subprocess.TimeoutExpired:
            kill_tree(process)
            exit_code = None
            status = "timeout"
        except BaseException:
            # The solver runs in its own group or session, so a Ctrl+C in the runner never
            # reaches it. Without this, it and the phase two child keep running and writing
            # to this same solution file after the runner is gone.
            kill_tree(process)
            # This instance gets no row, so its half-written solution has to go with it:
            # left on disk, --skip-existing would take it for a finished run.
            discarded = os.path.isfile(solution)
            if discarded:
                os.remove(solution)
            log.write("--- end of solver output ---\n")
            log.write("status: interrupted\n")
            log.write("seconds: " + str(round(time.monotonic() - started, 1)) + "\n")
            log.write("solution_discarded: " + str(discarded).lower() + "\n")
            raise
        seconds = round(time.monotonic() - started, 1)
        written = os.path.isfile(solution)
        if status == "ok" and not written:
            status = "no_solution"
        log.write("--- end of solver output ---\n")
        log.write("status: " + status + "\n")
        log.write("exit_code: " + ("killed" if exit_code is None else str(exit_code)) + "\n")
        log.write("seconds: " + str(seconds) + "\n")
        log.write("solution_written: " + str(written).lower() + "\n")

    return {
        "started_at": started_at,
        "dataset": dataset,
        "instance": instance,
        "machine": machine,
        "commit": commit,
        "status": status,
        "exit_code": "killed" if exit_code is None else exit_code,
        "seconds": seconds,
        "solution": display_path(root, solution) if written else "",
        "log": display_path(root, log_path),
    }


def append_run(csv_path: str, row: dict) -> None:
    """Appends one run to the CSV index, writing the header when the file is new.

    Args:
        csv_path: Path of `runs.csv`.
        row: The row to append.
    """
    is_new = not os.path.isfile(csv_path)
    with open(csv_path, "a", encoding="utf-8", newline="") as handle:
        writer = csv.DictWriter(handle, fieldnames=list(CSV_COLUMNS))
        if is_new:
            writer.writeheader()
        writer.writerow(row)


def parse_args(argv: list[str]) -> argparse.Namespace:
    """Parses the command line.

    Args:
        argv: Command line, program name first.

    Returns:
        The parsed arguments.
    """
    parser = argparse.ArgumentParser(
        prog="run_benchmark.py",
        description="Runs the official benchmark on this machine, one instance at a time.",
    )
    parser.add_argument(
        "--datasets",
        nargs="+",
        default=None,
        metavar="SET",
        help="dataset folders to run whole (default: a b x)",
    )
    parser.add_argument(
        "--instances",
        nargs="+",
        default=[],
        metavar="FILE",
        help="instance files to run, instead of whole datasets",
    )
    parser.add_argument(
        "--shard",
        default=None,
        metavar="K/N",
        help="run every N-th instance starting at the K-th, to split the work between machines",
    )
    parser.add_argument(
        "--out",
        default="solucoes",
        metavar="DIR",
        help="folder that receives the {a,b,x} subfolders (default: solucoes)",
    )
    parser.add_argument(
        "--jar",
        default=DEFAULT_JAR,
        metavar="FILE",
        help="solver jar (default: " + DEFAULT_JAR + ")",
    )
    parser.add_argument("--java", default="java", metavar="BIN", help="java binary (default: java)")
    parser.add_argument(
        "--xmx",
        default=DEFAULT_XMX,
        metavar="SIZE",
        help="maximum heap of the solver (default: " + DEFAULT_XMX + ")",
    )
    parser.add_argument(
        "--java-opt",
        action="append",
        dest="java_opts",
        default=[],
        metavar="OPT",
        help="extra JVM option, repeatable; needs the equals form, "
        "as in --java-opt=-Dwave.phaseTwo=off",
    )
    parser.add_argument(
        "--java-library-path",
        default=None,
        metavar="DIR",
        help="native library path, only for an OR-Tools built outside the jar",
    )
    parser.add_argument(
        "--timeout",
        type=int,
        default=MAX_SECONDS,
        metavar="SECONDS",
        help="hard limit per instance (default: " + str(MAX_SECONDS) + ")",
    )
    parser.add_argument(
        "--machine",
        default=socket.gethostname(),
        metavar="NAME",
        help="name recorded for this machine (default: its hostname)",
    )
    parser.add_argument(
        "--skip-existing",
        action="store_true",
        help="skip an instance that already has a solution file, to resume a split run; it "
        "looks at the file, not at how that run ended, so a partial solution is kept",
    )
    parser.add_argument("--dry-run", action="store_true", help="list what would run and exit")
    args = parser.parse_args(argv[1:])
    if args.instances and args.datasets is not None:
        parser.error("--instances and --datasets cannot be combined: --instances names the files")
    if args.datasets is None:
        args.datasets = list(DATASETS)
    return args


def main(argv: list[str]) -> int:
    """Runs the selected instances and reports what each one produced.

    Args:
        argv: Command line, program name first.

    Returns:
        Process exit code: 0 when every instance left a solution and none failed, 1 when an
        instance left no solution or ended as `failed` (its solution, if any, may be
        partial), 2 on bad usage, 130 when interrupted.
    """
    args = parse_args(argv)
    root = repo_root()
    args.out = os.path.abspath(os.path.join(root, args.out))
    try:
        instances = select_instances(root, args.datasets, args.instances, args.shard)
    except (ValueError, OSError) as error:
        print("error: " + str(error))
        return 2
    if not instances:
        print("error: no instance selected")
        return 2
    if not os.path.isfile(os.path.join(root, args.jar)):
        print("error: solver jar not found: " + args.jar)
        print("build it first: mvn clean package -DskipTests")
        return 2

    out_inside_repo = display_path(root, args.out)
    commit = commit_hash(root, "" if os.path.isabs(out_inside_repo) else out_inside_repo)
    if commit == "unknown":
        print("warning: no commit hash available; these runs cannot be traced to a commit")
    print("machine: " + args.machine)
    print("commit: " + commit)
    print("jar: " + args.jar)
    print("limit per instance: " + str(args.timeout) + "s")
    print("instances: " + str(len(instances)))
    if args.dry_run:
        for instance in instances:
            print("  " + instance)
        return 0

    os.makedirs(args.out, exist_ok=True)
    csv_path = os.path.join(args.out, RUNS_CSV)
    rows = []
    interrupted = False
    try:
        for position, instance in enumerate(instances, start=1):
            head = "[" + str(position) + "/" + str(len(instances)) + "] " + instance
            dataset = dataset_of(root, instance)
            name = os.path.splitext(os.path.basename(instance))[0]
            if args.skip_existing and os.path.isfile(os.path.join(args.out, dataset, name + ".txt")):
                print(head + " skipped, solution already there")
                continue
            print(head, flush=True)
            row = run_one(args, root, instance, args.machine, commit)
            append_run(csv_path, row)
            rows.append(row)
            print("  " + row["status"] + ", " + str(row["seconds"]) + "s", flush=True)
    except KeyboardInterrupt:
        interrupted = True
        print("")
        print("interrupted: the solver in flight was killed; its instance has no row and no "
              "solution left, so a resume runs it again")

    print("")
    print("runs: " + str(len(rows)) + " in " + display_path(root, csv_path))
    for status in ("ok", "timeout", "failed", "no_solution"):
        count = len([row for row in rows if row["status"] == status])
        if count:
            print("  " + status + ": " + str(count))
    problems = [row for row in rows if not row["solution"] or row["status"] == "failed"]
    if problems:
        print("instances to look at:")
        for row in problems:
            trouble = "no solution file" if not row["solution"] else "solution may be partial"
            print("  " + row["instance"] + " (" + row["status"] + ", " + trouble
                  + ", see " + row["log"] + ")")
    # An interrupted run is not a finished one, whatever the instances before it ended as.
    if interrupted:
        return 130
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
