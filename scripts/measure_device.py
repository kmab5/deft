"""Collect five cold launches or five prepared Read taps on Deft's isolated benchmark install."""
import argparse
import json
import re
import statistics
import subprocess
import time


PACKAGE = "com.kmab.deft.benchmark"
MAIN = "com.kmab.deft.MainActivity"
READER = "com.kmab.deft.feature.reader.ReaderActivity"


def fully_drawn(log, activity, after):
    for line in log.splitlines():
        if "Fully drawn " not in line or PACKAGE + "/" not in line or activity not in line:
            continue
        match = re.match(r"\s*(\d+\.\d+).*Fully drawn .*?: \+(?:(\d+)s)?(\d+)ms", line)
        if match and float(match[1]) >= after:
            return float(match[1]), 1000 * int(match[2] or 0) + int(match[3])
    return None


def run(args):
    def adb(*command):
        return subprocess.check_output([args.adb, "-s", args.serial, *command], text=True, timeout=35)

    if not adb("shell", "pm", "path", "--user", "0", PACKAGE).strip().startswith("package:"):
        raise ValueError("Install the release-derived benchmark APK before measuring")
    activity = MAIN if args.task == "launch" else READER
    observations = []
    for _ in range(5):
        if args.task == "launch":
            adb("shell", "am", "force-stop", PACKAGE)
            start = float(adb("shell", "date", "+%s.%N"))
            adb("shell", "am", "start", "-W", "-n", f"{PACKAGE}/{MAIN}")
        else:
            focused = adb("shell", "dumpsys window | grep -F mCurrentFocus")
            if not any("mCurrentFocus" in line and PACKAGE in line and MAIN in line for line in focused.splitlines()):
                raise ValueError("Bring the benchmark book detail screen to the foreground")
            x, y = args.tap
            # Timestamp and injection share a shell on the phone, excluding USB round-trip latency.
            start = float(adb("shell", f"date +%s.%N; input tap {x} {y}").strip())
        deadline = time.monotonic() + 15
        while time.monotonic() < deadline:
            log = adb("logcat", "-d", "-v", "epoch", "-T", f"{start:.3f}", "-s", "ActivityTaskManager:I")
            observed = fully_drawn(log, activity, start)
            if observed:
                event, activity_ms = observed
                elapsed = activity_ms if args.task == "launch" else round(1000 * (event - start), 1)
                observations.append(dict(duration_ms=elapsed, activity_ms=activity_ms, start=start, drawn=event))
                break
            time.sleep(0.15)
        else:
            raise ValueError(f"No fully-drawn event for {activity}; keep the raw log and check the visible screen")
        if args.task == "open":
            adb("shell", "input", "keyevent", "BACK")
            time.sleep(1)
        else:
            time.sleep(1)
    values = [item["duration_ms"] for item in observations]
    return dict(task=args.task, samples=observations, median_ms=statistics.median(values),
                slowest_ms=max(values), target_ms=1500 if args.task == "launch" else 1000)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--adb", default="adb")
    parser.add_argument("--serial", required=True)
    parser.add_argument("task", choices=["launch", "open"])
    parser.add_argument("--tap", nargs=2, type=int, metavar=("X", "Y"),
                        help="Read button center on the prepared benchmark book's detail screen")
    args = parser.parse_args()
    if args.task == "open" and (not args.tap or min(args.tap) < 0):
        parser.error("open requires valid --tap X Y coordinates")
    print(json.dumps(run(args), indent=2))
