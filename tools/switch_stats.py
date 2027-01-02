"""Summarize local Movable Camera switch timings without printing save names."""
import argparse
import gzip
import math
import re
from pathlib import Path
from statistics import median


SWITCH = re.compile(r"Hot switch .* in (\d+) ms \(checks (\d+) ms, logout (\d+) ms, login and terrain (\d+) ms\)")
FRAME = re.compile(r"Hot first world render completed (\d+) ms after selection")
SAVE = re.compile(r"Checkpoint I/O: saveAll (\d+) ms")
READBACK = re.compile(r"World and player readback took (\d+) ms")
PAUSE = re.compile(r"Source checkpoint verified from pause in (\d+) ms")


def read_log(lines, diagnostics=None):
    switches = []
    frames = []
    blocked = rollbacks = 0
    for line in lines:
        if diagnostics is not None:
            for name, pattern in (("saveAll", SAVE), ("readback", READBACK), ("pause check", PAUSE)):
                sample = pattern.search(line)
                if sample:
                    diagnostics.setdefault(name, []).append(int(sample.group(1)))
                    break
        match = SWITCH.search(line)
        if match:
            switches.append(tuple(map(int, match.groups())))
        elif "Stopped before disconnecting the current world" in line:
            blocked += 1
        elif "World handoff failed. Returning to the last checkpoint" in line:
            rollbacks += 1
        else:
            match = FRAME.search(line)
            if match:
                frames.append(int(match.group(1)))
    return switches, frames, blocked, rollbacks


def summary(label, values):
    times = sorted(values)
    if not times:
        return
    n = len(times)
    p95 = times[math.ceil(n * 0.95) - 1]
    print(f"{label:12} {n:5} {median(times):8g} {p95:7} {times[-1]:7}"
          f" {sum(t < 80 for t in times):7} {sum(t < 100 for t in times):7}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("logs", nargs="+", type=Path, help="Minecraft .log or .log.gz files")
    parser.add_argument("--saves", action="store_true", help="Also report independent save and verification timings")
    args = parser.parse_args()
    for path in args.logs:
        diagnostics = {} if args.saves else None
        reader = gzip.open if path.suffix == ".gz" else open
        with reader(path, "rt", encoding="utf-8", errors="replace") as file:
            switches, frames, blocked, rollbacks = read_log(file, diagnostics)
        print(f"{path.name}   blocked before disconnect = {blocked}   recovery attempts = {rollbacks}")
        if not switches and not frames and not diagnostics:
            print("No completed switch timings found.")
            continue
        print("ms               n      p50     p95     max     <80    <100")
        summary("arrival", (row[0] for row in switches))
        summary("first frame", frames)
        if switches:
            stages = [median(column) for column in list(zip(*switches))[1:]]
            print("Stage medians (ms)   checks = %g   logout = %g   login = %g" % tuple(stages))
        if diagnostics:
            print("Independent timings (may include pauses without a switch, do not sum)")
            print("ms               n      p50     p95     max     <80    <100")
            for name, samples in diagnostics.items():
                summary(name, samples)


if __name__ == "__main__":
    main()
