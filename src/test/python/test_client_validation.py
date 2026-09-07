"""验收器必须拒绝缺失、陈旧、不完整和失败的结果。"""

from datetime import datetime, timezone
import importlib.util
import json
import os
from pathlib import Path
import tempfile
import time
import unittest


ROOT = Path(__file__).resolve().parents[3]
SPEC = importlib.util.spec_from_file_location("client_validation", ROOT / "tools/run-client-validation.py")
RUNNER = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(RUNNER)


class ClientValidationTest(unittest.TestCase):
    def setUp(self):
        self.directory = tempfile.TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)
        self.run = Path(self.directory.name)
        self.started = time.time() - 1
        self.path = self.run / "validation/terminalShot.json"
        self.path.parent.mkdir()

    def result(self, **overrides):
        result = dict(scenario="terminalShot", status="PASS", completion=True, scope="终端验收",
                      checks=[dict(name="interaction", passed=True)],
                      timestamp=datetime.now(timezone.utc).isoformat())
        result.update(overrides)
        self.path.write_text(json.dumps(result), encoding="utf-8")

    def verdict(self, exit_code=0, timed_out=False, scenarios=None):
        return RUNNER.evaluate_results(self.run, ["terminalShot"] if scenarios is None else scenarios,
                                       self.started, exit_code, timed_out)[0]

    def test_current_complete_success_passes(self):
        self.result(timestamp=datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%S.%f") + "123Z")
        self.assertTrue(self.verdict())

    def test_zero_exit_without_result_or_scenario_fails(self):
        self.assertFalse(self.verdict())
        self.result()
        self.assertFalse(self.verdict(scenarios=[]))

    def test_failed_check_cannot_be_hidden_by_pass_status(self):
        self.result(checks=[dict(name="interaction", passed=False)])
        self.assertFalse(self.verdict())

    def test_incomplete_and_wrong_scenario_fail(self):
        for fields in [dict(completion=False), dict(status="FAIL"), dict(scenario="configAutoShot")]:
            with self.subTest(fields=fields):
                self.result(**fields)
                self.assertFalse(self.verdict())

    def test_stale_timestamp_or_file_fails(self):
        self.result(timestamp=datetime.fromtimestamp(self.started - 1, timezone.utc).isoformat())
        self.assertFalse(self.verdict())
        self.result()
        os.utime(self.path, (self.started - 1, self.started - 1))
        self.assertFalse(self.verdict())

    def test_timeout_or_process_failure_overrides_pass(self):
        self.result()
        self.assertFalse(self.verdict(timed_out=True))
        self.assertFalse(self.verdict(exit_code=1))
        self.assertFalse(self.verdict(exit_code=None))

    def test_invalid_json_and_malformed_checks_fail(self):
        self.path.write_text("{", encoding="utf-8")
        self.assertFalse(self.verdict())
        for checks in [None, {}, [None]]:
            with self.subTest(checks=checks):
                self.result(checks=checks)
                self.assertFalse(self.verdict())


if __name__ == "__main__":
    unittest.main()
