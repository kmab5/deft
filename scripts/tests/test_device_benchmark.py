import sys
import tempfile
import unittest
from pathlib import Path
from zipfile import ZipFile

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from device_benchmark import frame_times, timings, write_book
from measure_device import MAIN, fully_drawn


class DeviceBenchmarkTest(unittest.TestCase):
    def test_fully_drawn_excludes_stale_and_production_events(self):
        log = ("111.100  0 I ActivityTaskManager: Fully drawn com.kmab.deft.benchmark/com.kmab.deft.MainActivity: +56ms\n"
               "111.400  0 I ActivityTaskManager: Fully drawn com.kmab.deft/com.kmab.deft.MainActivity: +23ms\n"
               "112.110  0 I ActivityTaskManager: Fully drawn com.kmab.deft.benchmark/com.kmab.deft.MainActivity: +1s015ms\n")
        self.assertEqual(fully_drawn(log, MAIN, 111.2), (112.110, 1015))
        self.assertIsNone(fully_drawn(log, MAIN, 113))

    def test_fixture_is_repeatable_and_different_titles_have_distinct_content(self):
        with tempfile.TemporaryDirectory() as directory:
            paths = [Path(directory) / f"{i}.epub" for i in range(3)]
            for path, number in zip(paths, [2, 2, 3]):
                write_book(path, number)
            self.assertEqual(paths[0].read_bytes(), paths[1].read_bytes())
            self.assertNotEqual(paths[0].read_bytes(), paths[2].read_bytes())
            with ZipFile(paths[0]) as archive:
                self.assertEqual(archive.namelist()[0], "mimetype")
                self.assertIn(b"Reading sample 0002", archive.read("book.opf"))

    def test_visible_frame_samples_require_five_per_task_and_report_slowest(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "samples.csv"
            rows = ["task,start_frame,ready_frame,fps"]
            for task in ["launch", "open"]:
                rows.extend(f"{task},5,{frame},100" for frame in [85, 55, 45, 75, 95])
            path.write_text("\n".join(rows))
            result = timings(path)
            self.assertEqual(result["open"]["median_ms"], 700)
            self.assertEqual(result["launch"]["slowest_ms"], 900)
            path.write_text("\n".join(rows[:-1]))
            with self.assertRaisesRegex(ValueError, "exactly five"):
                timings(path)

    def test_frame_report_uses_completed_unflagged_frames_and_named_columns(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "frames.txt"
            path.write_text("Window A\n---PROFILEDATA---\nFlags,IntendedVsync,Vsync,FrameCompleted,\n"
                            "0,1000000,0,31000000,\n0,1000000,0,6000000,\n"
                            "0,1000000,0,9223372036854775807,\n1,1000000,0,9000000,\n---PROFILEDATA---\n")
            result = frame_times(path)
            self.assertEqual(result["frame_count"], 2)
            self.assertEqual(result["frames_over_60hz_budget"], 1)
            self.assertEqual(result["p95_ms"], 30)
            path.write_text("Window has no visible frames")
            with self.assertRaisesRegex(ValueError, "No completed"):
                frame_times(path)
