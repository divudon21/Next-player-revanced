#!/usr/bin/env python3
"""Unit tests for the autonomous YouTube monitoring classification and AI repair agent."""

from __future__ import annotations

import json
import sys
import tempfile
import unittest
from datetime import datetime, timedelta, timezone
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

import youtube_ai_healer as healer  # noqa: E402
import youtube_monitor_probe as monitor  # noqa: E402


class YoutubeSelfHealTests(unittest.TestCase):
    def test_healthy_probe_classification(self) -> None:
        report = {
            "overall_passed": True,
            "expired_recovery_ok": True,
            "categories": {"standard_4k": True, "hdr10_4k": True, "uhd_8k": True},
            "results": [{"category": "uhd_8k", "max_height": 4320}],
        }
        diag = monitor.classify_probe_outcome(
            report=report,
            gradle_exit_code=0,
            gradle_log="BUILD SUCCESSFUL",
            reachability={"youtube_reachable": True},
        )
        self.assertEqual(diag["classification"], "HEALTHY")
        self.assertFalse(diag["requires_code_repair"])

    def test_external_outage_does_not_trigger_code_repair(self) -> None:
        report = {
            "overall_passed": False,
            "expired_recovery_ok": False,
            "categories": {"standard_4k": False, "hdr10_4k": False, "uhd_8k": False},
            "results": [
                {
                    "category": "standard_4k",
                    "video_id": "aqz-KE-bpKQ",
                    "extracted": False,
                    "error_class": "UnknownHostException",
                    "error_message": "Unable to resolve host www.youtube.com",
                }
            ],
        }
        diag = monitor.classify_probe_outcome(
            report=report,
            gradle_exit_code=1,
            gradle_log="UnknownHostException",
            reachability={"youtube_reachable": False},
        )
        self.assertEqual(diag["classification"], "EXTERNAL_OUTAGE")
        self.assertFalse(diag["requires_code_repair"])

    def test_datacenter_bot_challenge_is_distinguished_from_extractor_bug(self) -> None:
        for err_cls, err_msg in (
            ("ReCaptchaException", "Sign in to confirm you're not a bot"),
            (
                "SignInConfirmNotBotException",
                "YouTube requested sign-in or bot verification on this connection. Try again later.",
            ),
        ):
            report = {
                "overall_passed": False,
                "expired_recovery_ok": False,
                "categories": {"standard_4k": False, "hdr10_4k": False, "uhd_8k": False},
                "results": [
                    {
                        "category": "standard_4k",
                        "video_id": "aqz-KE-bpKQ",
                        "extracted": False,
                        "error_class": err_cls,
                        "error_message": err_msg,
                    }
                ],
            }
            diag = monitor.classify_probe_outcome(
                report=report,
                gradle_exit_code=1,
                gradle_log=err_msg,
                reachability={"youtube_reachable": True},
            )
            self.assertEqual(diag["classification"], "BOT_CHALLENGE_DATACENTER")
            self.assertFalse(diag["requires_code_repair"])

    def test_genuine_signature_or_403_triggers_extractor_failure(self) -> None:
        report = {
            "overall_passed": False,
            "expired_recovery_ok": False,
            "categories": {"standard_4k": False, "hdr10_4k": False, "uhd_8k": False},
            "results": [
                {
                    "category": "standard_4k",
                    "video_id": "aqz-KE-bpKQ",
                    "extracted": True,
                    "video_range_ok": False,
                    "video_range_status": 403,
                    "video_range_error": "HTTP 403 bytes=0",
                    "audio_range_ok": True,
                }
            ],
        }
        diag = monitor.classify_probe_outcome(
            report=report,
            gradle_exit_code=1,
            gradle_log="HTTP 403 on video range check",
            reachability={"youtube_reachable": True},
        )
        self.assertEqual(diag["classification"], "EXTRACTOR_FAILURE")
        self.assertTrue(diag["requires_code_repair"])
        self.assertEqual(len(diag["fingerprint"]), 16)

    def test_edit_sandbox_blocks_signing_workflows_and_traversal(self) -> None:
        self.assertTrue(
            healer.is_path_allowed(
                "nextplayer/feature/player/src/main/java/dev/anilbeesetti/nextplayer/feature/player/youtube/YoutubeMediaResolver.kt"
            )
        )
        self.assertTrue(healer.is_path_allowed("nextplayer/gradle/libs.versions.toml"))
        self.assertFalse(healer.is_path_allowed(".github/workflows/build-apk.yml"))
        self.assertFalse(healer.is_path_allowed("nextplayer/app/debug.keystore"))
        self.assertFalse(healer.is_path_allowed("nextplayer/feature/player/src/main/java/dev/anilbeesetti/nextplayer/feature/player/PlayerActivity.kt"))
        self.assertFalse(healer.is_path_allowed("../outside.txt"))

    def test_circuit_breaker_cooldown_and_max_attempts(self) -> None:
        now = datetime(2026, 12, 26, 12, 0, 0, tzinfo=timezone.utc)
        recent = (now - timedelta(hours=2)).strftime("%Y-%m-%dT%H:%M:%SZ")
        old = (now - timedelta(hours=20)).strftime("%Y-%m-%dT%H:%M:%SZ")

        state_recent = {"attempts": {"fp1": {"count": 1, "last_attempt_utc": recent}}}
        ok, _ = healer.check_circuit_breaker(state_recent, "fp1", max_attempts=2, cooldown_hours=12, now=now)
        self.assertFalse(ok)

        state_old = {"attempts": {"fp1": {"count": 1, "last_attempt_utc": old}}}
        ok, _ = healer.check_circuit_breaker(state_old, "fp1", max_attempts=2, cooldown_hours=12, now=now)
        self.assertTrue(ok)

        state_maxed = {"attempts": {"fp1": {"count": 2, "last_attempt_utc": old}}}
        ok, _ = healer.check_circuit_breaker(state_maxed, "fp1", max_attempts=2, cooldown_hours=12, now=now)
        self.assertFalse(ok)

    def test_version_bump_increments_patch_and_version_code(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            gradle = Path(tmp) / "build.gradle.kts"
            gradle.write_text(
                'android {\n  defaultConfig {\n    versionCode = 23\n    versionName = "1.0.17"\n  }\n}\n',
                encoding="utf-8",
            )
            old_c, old_n, new_c, new_n = healer.bump_app_version(gradle)
            self.assertEqual((old_c, old_n, new_c, new_n), (23, "1.0.17", 24, "1.0.18"))
            text = gradle.read_text(encoding="utf-8")
            self.assertIn("versionCode = 24", text)
            self.assertIn('versionName = "1.0.18"', text)

    def test_ai_repair_loop_executes_tool_calls_and_verifies(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            target_rel = "nextplayer/feature/player/src/main/java/dev/anilbeesetti/nextplayer/feature/player/youtube/YoutubeOkHttpDownloader.kt"
            target = root / target_rel
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text('const val CLIENT_VER = "21.03.2"\n', encoding="utf-8")

            calls = {"turn": 0, "gradle": []}

            def fake_gradle(mode: str) -> tuple[int, str]:
                calls["gradle"].append(mode)
                return 0, "BUILD SUCCESSFUL"

            toolkit = healer.RepairToolkit(
                repo_root=root,
                allowed_prefixes=healer.DEFAULT_ALLOWED_PREFIXES,
                forbidden_substrings=healer.DEFAULT_FORBIDDEN_SUBSTRINGS,
                gradle_runner=fake_gradle,
            )

            responses = [
                {
                    "content": [
                        {
                            "type": "tool_use",
                            "id": "t1",
                            "name": "edit_allowed_file",
                            "input": {
                                "path": target_rel,
                                "old_text": 'const val CLIENT_VER = "21.03.2"',
                                "new_text": 'const val CLIENT_VER = "21.04.0"',
                            },
                        }
                    ]
                },
                {
                    "content": [
                        {
                            "type": "tool_use",
                            "id": "t2",
                            "name": "run_gradle_verification",
                            "input": {"mode": "live_probe"},
                        }
                    ]
                },
                {
                    "content": [
                        {
                            "type": "tool_use",
                            "id": "t3",
                            "name": "finish_repair",
                            "input": {
                                "summary": "Updated clientVersion to 21.04.0",
                                "root_cause": "YouTube rejected stale client version",
                                "upstream_references": "yt-dlp#19001",
                            },
                        }
                    ]
                },
            ]

            def fake_requester(_url: str, _headers: dict[str, str], _payload: dict) -> dict:
                idx = calls["turn"]
                calls["turn"] += 1
                return responses[idx]

            res = healer.run_ai_repair_session(
                provider="anthropic",
                api_key="test-key",
                model="claude-sonnet-4-6",
                toolkit=toolkit,
                diagnosis={"classification": "EXTRACTOR_FAILURE"},
                research={"repos": {}},
                max_turns=6,
                requester=fake_requester,
            )
            self.assertTrue(res["finished"])
            self.assertIn("21.04.0", target.read_text(encoding="utf-8"))
            self.assertEqual(calls["gradle"], ["live_probe"])
            self.assertTrue(toolkit.last_verification_passed)

    def test_deterministic_newpipe_upgrade_only_applies_on_passing_tests(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            toml = root / "nextplayer/gradle/libs.versions.toml"
            toml.parent.mkdir(parents=True, exist_ok=True)
            toml.write_text('newpipeextractor = "v0.27.1"\n', encoding="utf-8")

            toolkit = healer.RepairToolkit(
                repo_root=root,
                allowed_prefixes=healer.DEFAULT_ALLOWED_PREFIXES,
                forbidden_substrings=healer.DEFAULT_FORBIDDEN_SUBSTRINGS,
                gradle_runner=lambda _mode: (0, "OK"),
            )
            res = healer.attempt_deterministic_newpipe_upgrade(root, toolkit, "v0.27.2")
            self.assertIsNotNone(res)
            self.assertIn('newpipeextractor = "v0.27.2"', toml.read_text(encoding="utf-8"))

            res_older = healer.attempt_deterministic_newpipe_upgrade(root, toolkit, "v0.27.1")
            self.assertIsNone(res_older)

    def test_secret_redaction(self) -> None:
        sample = "Leaked token ghp_AbCdEfGhIjKlMnOp1234567890 and AIzaSyD1234567890abcdef"
        redacted = healer.redact_secrets(sample)
        self.assertNotIn("ghp_AbCdEfGhIjKlMnOp1234567890", redacted)
        self.assertNotIn("AIzaSyD1234567890abcdef", redacted)


if __name__ == "__main__":
    unittest.main()
