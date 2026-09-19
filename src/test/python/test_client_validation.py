"""验收器必须拒绝缺失、陈旧、不完整和失败的结果。"""

from datetime import datetime, timezone
import importlib.util
import json
import os
from pathlib import Path
import socket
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

    def source(self, project, text):
        """在临时目录里造一份最小源码树（src + 四个构建文件）。"""
        (project / "src").mkdir(parents=True, exist_ok=True)
        (project / "src/Thing.java").write_text(text, encoding="utf-8")
        for name in ("build.gradle", "gradle.properties", "settings.gradle", "gradlew"):
            (project / name).write_text(name, encoding="utf-8")

    def test_workspace_must_match_repo_source(self):
        """陈旧工作区必须被拒绝：旧代码会把旧行为伪装成本轮结果。"""
        with tempfile.TemporaryDirectory() as directory:
            project, source = Path(directory) / "project", Path(directory) / "source"
            self.source(project, "same"), self.source(source, "same")
            self.assertTrue(RUNNER.workspace_is_current(project, source))
            self.source(project, "stale")
            self.assertFalse(RUNNER.workspace_is_current(project, source))

    def test_gradle_properties_are_parsed_from_command_line(self):
        parsed = RUNNER.parse_gradle_properties(
            ["runClient", "-Darsenalgraft.conquestMultiplayerPort=28764", "-Dother=1",
             "-Darsenalgraft.conquestMultiplayerRole=idle"])
        self.assertEqual(parsed, {"arsenalgraft.conquestMultiplayerPort": "28764",
                                  "arsenalgraft.conquestMultiplayerRole": "idle"})

    def test_multiplayer_preflight_rejects_silent_downgrades(self):
        """四类真实误诊的配置必须在启动客户端前就被拒绝。"""
        cases = [
            ({"arsenalgraft.conquestMultiplayerDir": "validation/multiplayer"}, "绝对路径"),
            ({"arsenalgraft.conquestMultiplayerPort": "not-a-port"}, "不是端口号"),
            ({"arsenalgraft.concurrencyGuests": "3",
              "arsenalgraft.concurrencyGuestNames": "A,A,B"}, "身份重复"),
            ({"arsenalgraft.concurrencyGuests": "3", "arsenalgraft.concurrencyGuestNames": "A,B,C",
              "arsenalgraft.conquestMultiplayerRole": "idle"}, "必须显式提供 conquestMultiplayerGuest"),
            ({"arsenalgraft.concurrencyGuests": "3", "arsenalgraft.concurrencyGuestNames": "A,B,C",
              "arsenalgraft.conquestMultiplayerRole": "idle",
              "arsenalgraft.conquestMultiplayerGuest": "D"}, "不在主机声明的并发客机名单里"),
        ]
        for properties, expected in cases:
            with self.subTest(properties=properties):
                reason = RUNNER.multiplayer_preflight(properties)
                self.assertIsNotNone(reason)
                self.assertIn(expected, reason)

    def test_multiplayer_preflight_accepts_valid_host_and_guest(self):
        host = {"arsenalgraft.conquestMultiplayerRole": "host",
                "arsenalgraft.conquestMultiplayerDir": "/tmp/mp", "arsenalgraft.concurrencyGuests": "3",
                "arsenalgraft.concurrencyGuestNames": "A,B,C"}
        with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as probe:
            probe.bind(("127.0.0.1", 0))
            free_port = probe.getsockname()[1]
        # 探测用的 socket 已关闭 → 端口空闲，主机配置应当被接受。
        host["arsenalgraft.conquestMultiplayerPort"] = str(free_port)
        self.assertIsNone(RUNNER.multiplayer_preflight(host))
        with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as listener:
            listener.bind(("127.0.0.1", free_port))
            listener.listen(1)
            # 端口被占时必须拒绝主机，但客机本来就要连这个端口，不能被拒绝。
            self.assertIn("已被占用", RUNNER.multiplayer_preflight(host))
            self.assertIsNone(RUNNER.multiplayer_preflight(
                {**host, "arsenalgraft.conquestMultiplayerRole": "idle",
                 "arsenalgraft.conquestMultiplayerGuest": "A"}))


if __name__ == "__main__":
    unittest.main()
