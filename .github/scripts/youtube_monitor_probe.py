#!/usr/bin/env python3
"""Classify live YouTube compatibility probe outcomes against real YouTube reachability."""

from __future__ import annotations

import argparse
import hashlib
import json
import os
import urllib.error
import urllib.request
from datetime import datetime, timezone
from pathlib import Path
from typing import Any


OUTAGE_HINTS = (
    "500",
    "502",
    "503",
    "504",
    "unknownhostexception",
    "sockettimeoutexception",
    "connectexception",
    "sslhandshakeexception",
    "failed to connect",
)

BOT_CHALLENGE_HINTS = (
    "sign in to confirm you're not a bot",
    "sign in to confirm you’re not a bot",
    "signinconfirmnotbotexception",
    "sign-in or bot verification",
    "youtube requested sign-in",
    "rate-limited this connection",
    "recaptcha",
    "confirm you are not a bot",
    "http 429",
    "too many requests",
)

EXTRACTOR_ERROR_HINTS = (
    "parsingexception",
    "extractionexception",
    "signature",
    "decipher",
    "throttling",
    "cipher",
    "no playable",
    "dash",
    "http 403",
    "forbidden",
    "403",
    "400",
    "410",
    "adaptiveformats",
    "playerresponse",
)


def utc_now_iso() -> str:
    return datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")


def http_get_status(url: str, timeout: float = 10.0) -> tuple[int | None, str]:
    req = urllib.request.Request(
        url,
        headers={"User-Agent": "NextPlayer-SelfHeal-Monitor/1.0"},
    )
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            body = resp.read(4096).decode("utf-8", errors="replace")
            return resp.status, body
    except urllib.error.HTTPError as err:
        return err.code, ""
    except Exception as err:  # noqa: BLE001
        return None, str(err)


def check_youtube_reachability() -> dict[str, Any]:
    s_204, b_204 = http_get_status("https://www.youtube.com/generate_204")
    s_oembed, b_oembed = http_get_status(
        "https://www.youtube.com/oembed?url=https://www.youtube.com/watch?v=aqz-KE-bpKQ&format=json"
    )
    reachable = (s_204 in (200, 204)) or (s_oembed == 200)
    return {
        "youtube_reachable": reachable,
        "generate_204_status": s_204,
        "generate_204_error": "" if s_204 else b_204[:200],
        "oembed_status": s_oembed,
        "oembed_error": "" if s_oembed else b_oembed[:200],
    }


def fetch_recent_upstream_signals(repos: list[str]) -> list[dict[str, Any]]:
    token = os.environ.get("GITHUB_TOKEN", "").strip()
    headers = {
        "Accept": "application/vnd.github+json",
        "User-Agent": "NextPlayer-SelfHeal-Monitor/1.0",
    }
    if token:
        headers["Authorization"] = f"Bearer {token}"

    signals: list[dict[str, Any]] = []
    for repo in repos:
        url = f"https://api.github.com/repos/{repo}/commits?per_page=3"
        req = urllib.request.Request(url, headers=headers)
        try:
            with urllib.request.urlopen(req, timeout=10.0) as resp:
                items = json.loads(resp.read().decode("utf-8"))
                for item in items[:3]:
                    commit = item.get("commit", {})
                    signals.append(
                        {
                            "repo": repo,
                            "sha": item.get("sha", "")[:8],
                            "date": commit.get("committer", {}).get("date", ""),
                            "message": commit.get("message", "").splitlines()[0][:140],
                        }
                    )
        except Exception:  # noqa: BLE001
            continue
    return signals


def extract_error_blobs(report: dict[str, Any], gradle_log: str) -> list[str]:
    blobs: list[str] = []
    for r in report.get("results", []):
        for key in (
            "error_class",
            "error_message",
            "video_range_error",
            "audio_range_error",
            "hdr_range_error",
        ):
            val = r.get(key)
            if val:
                blobs.append(f"{r.get('category')}/{r.get('video_id')}: {val}")
    if gradle_log.strip():
        for line in gradle_log.splitlines():
            low = line.lower()
            if any(k in low for k in ("exception", "failed", "http ", "error", "bot")):
                blobs.append(line.strip()[:240])
    return blobs


def compute_fingerprint(report: dict[str, Any], classification: str, errors: list[str]) -> str:
    categories = report.get("categories", {})
    failed_cats = sorted(k for k, v in categories.items() if not v)
    failed_checks = sorted(
        f"{r.get('category')}:{r.get('error_class') or ''}:{r.get('video_range_status') or ''}"
        for r in report.get("results", [])
        if not r.get("extracted")
        or not r.get("video_range_ok")
        or not r.get("audio_range_ok")
    )
    signature_basis = "|".join(
        [
            classification,
            ",".join(failed_cats),
            ",".join(failed_checks[:4]),
            ",".join(e[:60] for e in errors[:2]),
        ]
    )
    return hashlib.sha256(signature_basis.encode("utf-8")).hexdigest()[:16]


def classify_probe_outcome(
    report: dict[str, Any] | None,
    gradle_exit_code: int,
    gradle_log: str,
    reachability: dict[str, Any],
) -> dict[str, Any]:
    if report is None:
        raw_low = gradle_log.lower()
        if not reachability.get("youtube_reachable", True):
            classification = "EXTERNAL_OUTAGE"
            reason = "Probe execution failed while YouTube endpoints were unreachable."
        elif any(h in raw_low for h in BOT_CHALLENGE_HINTS) and not any(
            h in raw_low for h in ("signature", "decipher", "parsingexception")
        ):
            classification = "BOT_CHALLENGE_DATACENTER"
            reason = "YouTube returned datacenter IP bot verification without extractor syntax failure."
        elif any(h in raw_low for h in OUTAGE_HINTS):
            classification = "EXTERNAL_OUTAGE"
            reason = "Network or YouTube 5xx outage detected before probe JSON output."
        else:
            classification = "EXTRACTOR_FAILURE"
            reason = f"Live compatibility probe exited with code {gradle_exit_code} without report."
        fp = hashlib.sha256(f"{classification}|{gradle_log[-300:]}".encode("utf-8")).hexdigest()[:16]
        return {
            "classification": classification,
            "reason": reason,
            "fingerprint": fp,
            "requires_code_repair": classification == "EXTRACTOR_FAILURE",
            "errors": [line.strip()[:200] for line in gradle_log.splitlines()[-15:] if line.strip()],
        }

    overall_passed = bool(report.get("overall_passed"))
    categories = report.get("categories", {})
    expired_ok = bool(report.get("expired_recovery_ok", False))

    if overall_passed and gradle_exit_code == 0:
        max_8k = max(
            (r.get("max_height", 0) for r in report.get("results", []) if r.get("category") == "uhd_8k"),
            default=0,
        )
        return {
            "classification": "HEALTHY",
            "reason": (
                f"All compatibility checks passed (4K, HDR10, audio, DASH, byte-range, "
                f"expired-URL recovery; max observed uhd_8k height={max_8k}p)."
            ),
            "fingerprint": "healthy",
            "requires_code_repair": False,
            "errors": [],
            "categories": categories,
            "expired_recovery_ok": expired_ok,
        }

    errors = extract_error_blobs(report, gradle_log)
    joined_errors = "\n".join(errors).lower()

    if not reachability.get("youtube_reachable", True):
        classification = "EXTERNAL_OUTAGE"
        reason = "YouTube root endpoints failed reachability check during probe failure."
    elif (
        any(h in joined_errors for h in BOT_CHALLENGE_HINTS)
        and not any(h in joined_errors for h in ("parsingexception", "signature", "decipher", "throttling", "dash"))
    ):
        classification = "BOT_CHALLENGE_DATACENTER"
        reason = "YouTube presented datacenter bot/captcha verification rather than an extractor regression."
    elif (
        any(h in joined_errors for h in OUTAGE_HINTS)
        and not any(h in joined_errors for h in EXTRACTOR_ERROR_HINTS)
    ):
        classification = "EXTERNAL_OUTAGE"
        reason = "Failures match transient HTTP 5xx or network timeout from YouTube infrastructure."
    else:
        classification = "EXTRACTOR_FAILURE"
        reason = "YouTube remained reachable while live extraction, HDR10/4K, DASH, byte-range, or URL recovery failed."

    fp = compute_fingerprint(report, classification, errors)
    return {
        "classification": classification,
        "reason": reason,
        "fingerprint": fp,
        "requires_code_repair": classification == "EXTRACTOR_FAILURE",
        "errors": errors[:20],
        "categories": categories,
        "expired_recovery_ok": expired_ok,
    }


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--probe-json", default="/tmp/youtube-probe-report.json")
    parser.add_argument("--probe-log", default="/tmp/youtube-probe.log")
    parser.add_argument("--probe-exit-code", type=int, default=0)
    parser.add_argument("--config-file", default=".github/youtube-self-heal/probe-config.json")
    parser.add_argument("--output-json", default="/tmp/youtube-diagnosis.json")
    parser.add_argument("--skip-network", action="store_true")
    args = parser.parse_args()

    probe_path = Path(args.probe_json)
    report: dict[str, Any] | None = None
    if probe_path.exists():
        report = json.loads(probe_path.read_text(encoding="utf-8"))

    log_path = Path(args.probe_log)
    gradle_log = log_path.read_text(encoding="utf-8", errors="replace") if log_path.exists() else ""

    config = {}
    cfg_path = Path(args.config_file)
    if cfg_path.exists():
        config = json.loads(cfg_path.read_text(encoding="utf-8"))

    reachability = (
        {"youtube_reachable": True, "generate_204_status": 204, "oembed_status": 200}
        if args.skip_network
        else check_youtube_reachability()
    )
    diagnosis = classify_probe_outcome(
        report=report,
        gradle_exit_code=args.probe_exit_code,
        gradle_log=gradle_log,
        reachability=reachability,
    )
    diagnosis["checked_at_utc"] = utc_now_iso()
    diagnosis["reachability"] = reachability
    diagnosis["probe_report"] = report
    if diagnosis["classification"] != "HEALTHY" and not args.skip_network:
        diagnosis["upstream_recent_commits"] = fetch_recent_upstream_signals(
            config.get("upstream_repos", ["TeamNewPipe/NewPipeExtractor", "yt-dlp/yt-dlp"])
        )
    else:
        diagnosis["upstream_recent_commits"] = []

    out_path = Path(args.output_json)
    out_path.parent.mkdir(parents=True, exist_ok=True)
    out_path.write_text(json.dumps(diagnosis, indent=2), encoding="utf-8")

    print(f"Classification: {diagnosis['classification']}")
    print(f"Reason: {diagnosis['reason']}")
    print(f"Requires Code Repair: {diagnosis['requires_code_repair']}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
