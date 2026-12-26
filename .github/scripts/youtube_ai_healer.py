#!/usr/bin/env python3
"""Autonomous YouTube extractor research, AI code repair, verification, and release-prep agent."""

from __future__ import annotations

import argparse
import json
import os
import re
import subprocess
import urllib.error
import urllib.parse
import urllib.request
from datetime import datetime, timedelta, timezone
from pathlib import Path
from typing import Any


DEFAULT_ALLOWED_PREFIXES = (
    "nextplayer/gradle/libs.versions.toml",
    "nextplayer/feature/player/src/main/java/dev/anilbeesetti/nextplayer/feature/player/youtube/",
    "nextplayer/feature/player/src/test/java/dev/anilbeesetti/nextplayer/feature/player/youtube/",
)

DEFAULT_FORBIDDEN_SUBSTRINGS = (
    ".github/",
    "keystore",
    "signing",
    "gradle.properties",
    "local.properties",
)

SECRET_ENV_KEYS = (
    "ANTHROPIC_API_KEY",
    "OPENAI_API_KEY",
    "GEMINI_API_KEY",
    "OPENROUTER_API_KEY",
    "GITHUB_TOKEN",
    "YOUTUBE_COOKIES",
)


def utc_now() -> datetime:
    return datetime.now(timezone.utc)


def utc_now_iso() -> str:
    return utc_now().strftime("%Y-%m-%dT%H:%M:%SZ")


def redact_secrets(text: str) -> str:
    result = text
    for key in SECRET_ENV_KEYS:
        val = os.environ.get(key, "").strip()
        if len(val) >= 6:
            result = result.replace(val, f"[REDACTED:{key}]")
    result = re.sub(r"(gh[psor]_[A-Za-z0-9_]{12,}|sk-[A-Za-z0-9_-]{12,}|AIza[A-Za-z0-9_-]{16,})", "[REDACTED:TOKEN]", result)
    return result


def is_path_allowed(
    rel_path: str,
    allowed_prefixes: tuple[str, ...] = DEFAULT_ALLOWED_PREFIXES,
    forbidden_substrings: tuple[str, ...] = DEFAULT_FORBIDDEN_SUBSTRINGS,
) -> bool:
    norm = Path(rel_path.strip().lstrip("./")).as_posix()
    if ".." in norm.split("/") or norm.startswith("/"):
        return False
    low = norm.lower()
    if any(sub in low for sub in forbidden_substrings):
        return False
    return any(norm == prefix or norm.startswith(prefix) for prefix in allowed_prefixes)


def parse_semver_tuple(tag: str) -> tuple[int, int, int]:
    match = re.search(r"(\d+)\.(\d+)\.(\d+)", tag)
    if not match:
        return (0, 0, 0)
    return int(match.group(1)), int(match.group(2)), int(match.group(3))


def bump_app_version(build_gradle_path: Path) -> tuple[int, str, int, str]:
    text = build_gradle_path.read_text(encoding="utf-8")
    code_match = re.search(r"(versionCode\s*=\s*)(\d+)", text)
    name_match = re.search(r'(versionName\s*=\s*")(\d+\.\d+\.)(\d+)(")', text)
    if not code_match or not name_match:
        raise ValueError("Could not locate versionCode/versionName in app/build.gradle.kts")

    old_code = int(code_match.group(2))
    new_code = old_code + 1
    old_name = f"{name_match.group(2)}{name_match.group(3)}"
    new_patch = int(name_match.group(3)) + 1
    new_name = f"{name_match.group(2)}{new_patch}"

    updated = re.sub(r"(versionCode\s*=\s*)\d+", rf"\g<1>{new_code}", text, count=1)
    updated = re.sub(
        r'(versionName\s*=\s*")(\d+\.\d+\.)\d+(")',
        rf"\g<1>\g<2>{new_patch}\g<3>",
        updated,
        count=1,
    )
    build_gradle_path.write_text(updated, encoding="utf-8")
    return old_code, old_name, new_code, new_name


def check_circuit_breaker(
    state: dict[str, Any],
    fingerprint: str,
    max_attempts: int = 2,
    cooldown_hours: int = 12,
    now: datetime | None = None,
) -> tuple[bool, str]:
    now_dt = now or utc_now()
    attempts = state.get("attempts", {})
    entry = attempts.get(fingerprint)
    if not entry:
        return True, "No prior failed attempts for this fingerprint."

    count = int(entry.get("count", 0))
    last_ts = entry.get("last_attempt_utc", "")
    if last_ts:
        try:
            parsed = datetime.strptime(last_ts, "%Y-%m-%dT%H:%M:%SZ").replace(tzinfo=timezone.utc)
            if now_dt - parsed < timedelta(hours=cooldown_hours) and count >= 1:
                return False, f"Circuit breaker cooldown active until {parsed + timedelta(hours=cooldown_hours)} UTC."
        except ValueError:
            pass
    if count >= max_attempts:
        return False, f"Circuit breaker reached max attempts ({count}/{max_attempts}) for {fingerprint}."
    return True, f"Retry permitted ({count}/{max_attempts})."


def record_repair_attempt(
    state: dict[str, Any],
    fingerprint: str,
    status: str,
    summary: str,
) -> dict[str, Any]:
    attempts = state.setdefault("attempts", {})
    entry = attempts.setdefault(fingerprint, {"count": 0})
    if status == "REPAIRED":
        entry["count"] = 0
    else:
        entry["count"] = int(entry.get("count", 0)) + 1
    entry["last_attempt_utc"] = utc_now_iso()
    entry["last_status"] = status
    entry["last_summary"] = redact_secrets(summary)[:400]
    state["last_status"] = status
    state["last_checked_utc"] = utc_now_iso()
    return state


def github_api_get(path: str) -> Any:
    token = os.environ.get("GITHUB_TOKEN", "").strip()
    headers = {
        "Accept": "application/vnd.github+json",
        "User-Agent": "NextPlayer-SelfHeal-Agent/1.0",
    }
    if token:
        headers["Authorization"] = f"Bearer {token}"
    url = path if path.startswith("https://") else f"https://api.github.com/{path.lstrip('/')}"
    req = urllib.request.Request(url, headers=headers)
    with urllib.request.urlopen(req, timeout=15.0) as resp:
        return json.loads(resp.read().decode("utf-8"))


def fetch_latest_newpipe_tag() -> str | None:
    try:
        tags = github_api_get("repos/TeamNewPipe/NewPipeExtractor/tags?per_page=10")
        for tag in tags:
            name = str(tag.get("name", ""))
            if re.match(r"^v?\d+\.\d+\.\d+$", name):
                return name
    except Exception:  # noqa: BLE001
        return None
    return None


def gather_upstream_research(repos: list[str]) -> dict[str, Any]:
    research: dict[str, Any] = {"repos": {}, "latest_newpipe_tag": None}
    for repo in repos:
        repo_info: dict[str, Any] = {"commits": [], "issues": [], "releases": []}
        try:
            commits = github_api_get(f"repos/{repo}/commits?per_page=8")
            repo_info["commits"] = [
                {
                    "sha": c.get("sha", "")[:10],
                    "date": c.get("commit", {}).get("committer", {}).get("date", ""),
                    "message": c.get("commit", {}).get("message", "").splitlines()[0][:180],
                }
                for c in commits[:8]
            ]
        except Exception as err:  # noqa: BLE001
            repo_info["commits_error"] = str(err)

        try:
            issues = github_api_get(
                f"search/issues?q={urllib.parse.quote(f'repo:{repo} is:issue youtube sort:updated-desc')}&per_page=5"
            )
            repo_info["issues"] = [
                {
                    "number": i.get("number"),
                    "state": i.get("state"),
                    "title": i.get("title", "")[:160],
                }
                for i in issues.get("items", [])[:5]
            ]
        except Exception as err:  # noqa: BLE001
            repo_info["issues_error"] = str(err)

        try:
            releases = github_api_get(f"repos/{repo}/releases?per_page=3")
            repo_info["releases"] = [
                {"tag": r.get("tag_name"), "published_at": r.get("published_at")}
                for r in releases[:3]
            ]
        except Exception:  # noqa: BLE001
            pass

        research["repos"][repo] = repo_info
    research["latest_newpipe_tag"] = fetch_latest_newpipe_tag()
    return research


class RepairToolkit:
    """Sandboxed workspace + upstream research + Gradle verification tools."""

    def __init__(
        self,
        repo_root: Path,
        allowed_prefixes: tuple[str, ...],
        forbidden_substrings: tuple[str, ...],
        gradle_runner: Any | None = None,
    ) -> None:
        self.repo_root = repo_root.resolve()
        self.allowed_prefixes = allowed_prefixes
        self.forbidden_substrings = forbidden_substrings
        self.gradle_runner = gradle_runner or self._default_gradle_runner
        self.edited_files: set[str] = set()
        self.last_verification_passed = False

    def _default_gradle_runner(self, mode: str) -> tuple[int, str]:
        nextplayer_dir = self.repo_root / "nextplayer"
        gradlew = nextplayer_dir / "gradlew"
        if gradlew.exists():
            gradlew.chmod(gradlew.stat().st_mode | 0o111)

        common_flags = ["-PnextlibPath=../nextlib", "--no-configuration-cache", "--no-daemon"]
        mirror_init = Path("/tmp/gradle-maven-mirror.gradle")
        if mirror_init.exists():
            common_flags.extend(["--init-script", str(mirror_init)])

        if mode == "unit_and_lint":
            cmd = ["./gradlew", "ktlintCheck", ":feature:player:testDebugUnitTest", *common_flags]
        elif mode == "live_probe":
            cmd = [
                "./gradlew",
                ":feature:player:testDebugUnitTest",
                "--tests",
                "dev.anilbeesetti.nextplayer.feature.player.youtube.YoutubeLiveCompatibilityProbeTest",
                "-Dyoutube.live.probe=true",
                "-Dyoutube.probe.config=../.github/youtube-self-heal/probe-config.json",
                "-Dyoutube.probe.output=/tmp/youtube-probe-verify.json",
                "--rerun-tasks",
                *common_flags,
            ]
        else:
            return 2, f"Unsupported mode: {mode}"

        env = os.environ.copy()
        if mode == "live_probe":
            env["YOUTUBE_LIVE_PROBE"] = "true"
            env["YOUTUBE_PROBE_CONFIG"] = "../.github/youtube-self-heal/probe-config.json"
            env["YOUTUBE_PROBE_OUTPUT"] = "/tmp/youtube-probe-verify.json"

        proc = subprocess.run(
            cmd,
            cwd=str(nextplayer_dir),
            env=env,
            capture_output=True,
            text=True,
            timeout=900,
        )
        combined = (proc.stdout + "\n" + proc.stderr)[-6000:]
        return proc.returncode, redact_secrets(combined)

    def _safe_resolve(self, rel_path: str) -> Path:
        norm = Path(rel_path.strip().lstrip("./"))
        resolved = (self.repo_root / norm).resolve()
        if resolved != self.repo_root and self.repo_root not in resolved.parents:
            raise PermissionError(f"Path escapes repository root: {rel_path}")
        return resolved

    def list_youtube_files(self) -> list[str]:
        files: list[str] = []
        for candidate in (
            self.repo_root / "nextplayer/gradle/libs.versions.toml",
            self.repo_root / ".github/youtube-self-heal/last-known-good.json",
        ):
            if candidate.exists():
                files.append(candidate.relative_to(self.repo_root).as_posix())
        for base in (
            self.repo_root / "nextplayer/feature/player/src/main/java/dev/anilbeesetti/nextplayer/feature/player/youtube",
            self.repo_root / "nextplayer/feature/player/src/test/java/dev/anilbeesetti/nextplayer/feature/player/youtube",
        ):
            if base.exists():
                for p in sorted(base.rglob("*")):
                    if p.is_file():
                        files.append(p.relative_to(self.repo_root).as_posix())
        return files

    def read_workspace_file(self, path: str, start_line: int = 1, end_line: int = 250) -> str:
        resolved = self._safe_resolve(path)
        if not resolved.exists():
            return f"ERROR: File not found: {path}"
        lines = resolved.read_text(encoding="utf-8").splitlines()
        start = max(1, start_line)
        end = min(len(lines), max(start, end_line))
        numbered = [f"{idx}: {lines[idx - 1]}" for idx in range(start, end + 1)]
        return "\n".join(numbered)

    def edit_allowed_file(self, path: str, old_text: str, new_text: str) -> str:
        if not is_path_allowed(path, self.allowed_prefixes, self.forbidden_substrings):
            return f"DENIED: Edits to '{path}' violate autonomous repair sandbox."
        resolved = self._safe_resolve(path)
        if not resolved.exists():
            return f"ERROR: File not found: {path}"
        content = resolved.read_text(encoding="utf-8")
        count = content.count(old_text)
        if count != 1:
            return f"ERROR: old_text matched {count} times (must match exactly once)."
        resolved.write_text(content.replace(old_text, new_text, 1), encoding="utf-8")
        self.edited_files.add(resolved.relative_to(self.repo_root).as_posix())
        self.last_verification_passed = False
        return f"OK: Updated {path}."

    def write_allowed_file(self, path: str, content: str) -> str:
        if not is_path_allowed(path, self.allowed_prefixes, self.forbidden_substrings):
            return f"DENIED: Writes to '{path}' violate autonomous repair sandbox."
        resolved = self._safe_resolve(path)
        resolved.parent.mkdir(parents=True, exist_ok=True)
        resolved.write_text(content, encoding="utf-8")
        self.edited_files.add(resolved.relative_to(self.repo_root).as_posix())
        self.last_verification_passed = False
        return f"OK: Wrote {path}."

    def search_upstream_repo(self, repo: str, query: str) -> str:
        if repo not in ("TeamNewPipe/NewPipeExtractor", "yt-dlp/yt-dlp", "yuliskov/MediaServiceCore"):
            return "DENIED: Only approved upstream extractor repos may be queried."
        try:
            q = urllib.parse.quote(f"repo:{repo} {query}")
            data = github_api_get(f"search/issues?q={q}&per_page=5")
            items = [
                f"#{it.get('number')} [{it.get('state')}]: {it.get('title')}"
                for it in data.get("items", [])[:5]
            ]
            return "\n".join(items) if items else "No matching issues/PRs found."
        except Exception as err:  # noqa: BLE001
            return f"ERROR querying upstream issues: {err}"

    def fetch_upstream_file(self, repo: str, path: str, ref: str = "HEAD") -> str:
        if repo not in ("TeamNewPipe/NewPipeExtractor", "yt-dlp/yt-dlp", "yuliskov/MediaServiceCore"):
            return "DENIED: Only approved upstream extractor repos may be fetched."
        try:
            url = f"https://api.github.com/repos/{repo}/contents/{path.lstrip('/')}?ref={urllib.parse.quote(ref)}"
            req = urllib.request.Request(
                url,
                headers={
                    "Accept": "application/vnd.github.raw+json",
                    "User-Agent": "NextPlayer-SelfHeal-Agent/1.0",
                },
            )
            token = os.environ.get("GITHUB_TOKEN", "").strip()
            if token:
                req.add_header("Authorization", f"Bearer {token}")
            with urllib.request.urlopen(req, timeout=15.0) as resp:
                return resp.read(16000).decode("utf-8", errors="replace")
        except Exception as err:  # noqa: BLE001
            return f"ERROR fetching upstream file: {err}"

    def run_gradle_verification(self, mode: str) -> str:
        code, output = self.gradle_runner(mode)
        if code == 0 and mode == "live_probe":
            self.last_verification_passed = True
        return f"EXIT_CODE={code}\n{output}"

    def execute(self, name: str, args: dict[str, Any]) -> str:
        if name == "list_youtube_files":
            return "\n".join(self.list_youtube_files())
        if name == "read_workspace_file":
            return self.read_workspace_file(
                args["path"],
                int(args.get("start_line", 1)),
                int(args.get("end_line", 250)),
            )
        if name == "edit_allowed_file":
            return self.edit_allowed_file(args["path"], args["old_text"], args["new_text"])
        if name == "write_allowed_file":
            return self.write_allowed_file(args["path"], args["content"])
        if name == "search_upstream_repo":
            return self.search_upstream_repo(args["repo"], args["query"])
        if name == "fetch_upstream_file":
            return self.fetch_upstream_file(args["repo"], args["path"], args.get("ref", "HEAD"))
        if name == "run_gradle_verification":
            return self.run_gradle_verification(args["mode"])
        return f"ERROR: Unknown tool '{name}'"


TOOL_DEFINITIONS: list[dict[str, Any]] = [
    {
        "name": "list_youtube_files",
        "description": "List editable YouTube extractor source/test files and dependency catalog.",
        "parameters": {"type": "object", "properties": {}, "required": []},
    },
    {
        "name": "read_workspace_file",
        "description": "Read line range from a repository file.",
        "parameters": {
            "type": "object",
            "properties": {
                "path": {"type": "string"},
                "start_line": {"type": "integer"},
                "end_line": {"type": "integer"},
            },
            "required": ["path"],
        },
    },
    {
        "name": "edit_allowed_file",
        "description": "Replace exact old_text with new_text in an allowed YouTube extractor/test/version file.",
        "parameters": {
            "type": "object",
            "properties": {
                "path": {"type": "string"},
                "old_text": {"type": "string"},
                "new_text": {"type": "string"},
            },
            "required": ["path", "old_text", "new_text"],
        },
    },
    {
        "name": "write_allowed_file",
        "description": "Write complete file content to an allowed YouTube extractor/test file.",
        "parameters": {
            "type": "object",
            "properties": {
                "path": {"type": "string"},
                "content": {"type": "string"},
            },
            "required": ["path", "content"],
        },
    },
    {
        "name": "search_upstream_repo",
        "description": "Search recent upstream YouTube extractor issues/PRs in NewPipeExtractor, yt-dlp, or MediaServiceCore.",
        "parameters": {
            "type": "object",
            "properties": {
                "repo": {"type": "string"},
                "query": {"type": "string"},
            },
            "required": ["repo", "query"],
        },
    },
    {
        "name": "fetch_upstream_file",
        "description": "Fetch raw file content from NewPipeExtractor, yt-dlp, or MediaServiceCore.",
        "parameters": {
            "type": "object",
            "properties": {
                "repo": {"type": "string"},
                "path": {"type": "string"},
                "ref": {"type": "string"},
            },
            "required": ["repo", "path"],
        },
    },
    {
        "name": "run_gradle_verification",
        "description": "Run Gradle verification: mode='unit_and_lint' or mode='live_probe'.",
        "parameters": {
            "type": "object",
            "properties": {
                "mode": {"type": "string", "enum": ["unit_and_lint", "live_probe"]},
            },
            "required": ["mode"],
        },
    },
    {
        "name": "finish_repair",
        "description": "Conclude repair after run_gradle_verification('unit_and_lint') and ('live_probe') passed.",
        "parameters": {
            "type": "object",
            "properties": {
                "summary": {"type": "string"},
                "root_cause": {"type": "string"},
                "upstream_references": {"type": "string"},
            },
            "required": ["summary", "root_cause", "upstream_references"],
        },
    },
]


def detect_llm_provider() -> tuple[str, str, str] | None:
    if os.environ.get("ANTHROPIC_API_KEY", "").strip():
        return (
            "anthropic",
            os.environ["ANTHROPIC_API_KEY"].strip(),
            os.environ.get("YOUTUBE_HEAL_MODEL", "claude-sonnet-4-6"),
        )
    if os.environ.get("OPENAI_API_KEY", "").strip():
        return (
            "openai",
            os.environ["OPENAI_API_KEY"].strip(),
            os.environ.get("YOUTUBE_HEAL_MODEL", "gpt-4.1"),
        )
    if os.environ.get("OPENROUTER_API_KEY", "").strip():
        return (
            "openrouter",
            os.environ["OPENROUTER_API_KEY"].strip(),
            os.environ.get("YOUTUBE_HEAL_MODEL", "anthropic/claude-sonnet-4.6"),
        )
    if os.environ.get("GEMINI_API_KEY", "").strip():
        return (
            "gemini",
            os.environ["GEMINI_API_KEY"].strip(),
            os.environ.get("YOUTUBE_HEAL_MODEL", "gemini-2.5-pro"),
        )
    return None


def http_post_json(url: str, headers: dict[str, str], payload: dict[str, Any]) -> dict[str, Any]:
    req = urllib.request.Request(
        url,
        data=json.dumps(payload).encode("utf-8"),
        headers={"Content-Type": "application/json", **headers},
        method="POST",
    )
    with urllib.request.urlopen(req, timeout=120.0) as resp:
        return json.loads(resp.read().decode("utf-8"))


def run_ai_repair_session(
    provider: str,
    api_key: str,
    model: str,
    toolkit: RepairToolkit,
    diagnosis: dict[str, Any],
    research: dict[str, Any],
    max_turns: int = 18,
    requester: Any = http_post_json,
) -> dict[str, Any]:
    system_prompt = (
        "You are an autonomous Android/Kotlin YouTube compatibility engineer maintaining Next Player.\n"
        "Strict rules:\n"
        "1. Preserve HDR10, HDR10+, 4K, 8K, audio, quality selection, and unrelated player code.\n"
        "2. Inspect failing code and upstream NewPipeExtractor / yt-dlp / MediaServiceCore before editing.\n"
        "3. Match Next Player KtLint rules (trailing commas, sorted imports, 100-char lines, vertical multi-arg calls).\n"
        "4. Before calling finish_repair, run BOTH run_gradle_verification('unit_and_lint') and run_gradle_verification('live_probe') until EXIT_CODE=0."
    )
    user_prompt = (
        "Live YouTube compatibility monitoring detected a genuine EXTRACTOR_FAILURE.\n"
        f"Diagnosis:\n{json.dumps(diagnosis, indent=2)[:7000]}\n\n"
        f"Recent upstream research:\n{json.dumps(research, indent=2)[:5000]}\n\n"
        "Investigate, repair using minimal clean edits inside the YouTube module, verify all tests and live probe pass, then call finish_repair."
    )

    if provider == "anthropic":
        return _run_anthropic_loop(api_key, model, system_prompt, user_prompt, toolkit, max_turns, requester)
    if provider in ("openai", "openrouter"):
        endpoint = (
            "https://api.openai.com/v1/chat/completions"
            if provider == "openai"
            else "https://openrouter.ai/api/v1/chat/completions"
        )
        return _run_openai_loop(endpoint, api_key, model, system_prompt, user_prompt, toolkit, max_turns, requester)
    if provider == "gemini":
        return _run_gemini_loop(api_key, model, system_prompt, user_prompt, toolkit, max_turns, requester)
    return {"finished": False, "summary": f"Unsupported LLM provider: {provider}"}


def _run_anthropic_loop(
    api_key: str,
    model: str,
    system_prompt: str,
    user_prompt: str,
    toolkit: RepairToolkit,
    max_turns: int,
    requester: Any,
) -> dict[str, Any]:
    tools = [
        {
            "name": t["name"],
            "description": t["description"],
            "input_schema": t["parameters"],
        }
        for t in TOOL_DEFINITIONS
    ]
    messages: list[dict[str, Any]] = [{"role": "user", "content": user_prompt}]
    headers = {"x-api-key": api_key, "anthropic-version": "2023-06-01"}

    for _ in range(max_turns):
        resp = requester(
            "https://api.anthropic.com/v1/messages",
            headers,
            {
                "model": model,
                "max_tokens": 4096,
                "system": system_prompt,
                "tools": tools,
                "messages": messages,
            },
        )
        content = resp.get("content", [])
        messages.append({"role": "assistant", "content": content})
        tool_uses = [c for c in content if c.get("type") == "tool_use"]
        if not tool_uses:
            break
        tool_results = []
        for use in tool_uses:
            name = use["name"]
            args = use.get("input", {})
            if name == "finish_repair":
                return {
                    "finished": True,
                    "summary": args.get("summary", ""),
                    "root_cause": args.get("root_cause", ""),
                    "upstream_references": args.get("upstream_references", ""),
                }
            output = toolkit.execute(name, args)
            tool_results.append({"type": "tool_result", "tool_use_id": use["id"], "content": output[:12000]})
        messages.append({"role": "user", "content": tool_results})

    return {"finished": False, "summary": "Anthropic agent loop ended without finish_repair."}


def _run_openai_loop(
    endpoint: str,
    api_key: str,
    model: str,
    system_prompt: str,
    user_prompt: str,
    toolkit: RepairToolkit,
    max_turns: int,
    requester: Any,
) -> dict[str, Any]:
    tools = [{"type": "function", "function": t} for t in TOOL_DEFINITIONS]
    messages: list[dict[str, Any]] = [
        {"role": "system", "content": system_prompt},
        {"role": "user", "content": user_prompt},
    ]
    headers = {"Authorization": f"Bearer {api_key}"}

    for _ in range(max_turns):
        resp = requester(
            endpoint,
            headers,
            {"model": model, "messages": messages, "tools": tools, "tool_choice": "auto"},
        )
        choice = resp["choices"][0]["message"]
        messages.append(choice)
        calls = choice.get("tool_calls") or []
        if not calls:
            break
        for call in calls:
            fn = call["function"]
            name = fn["name"]
            args = json.loads(fn.get("arguments") or "{}")
            if name == "finish_repair":
                return {
                    "finished": True,
                    "summary": args.get("summary", ""),
                    "root_cause": args.get("root_cause", ""),
                    "upstream_references": args.get("upstream_references", ""),
                }
            output = toolkit.execute(name, args)
            messages.append({"role": "tool", "tool_call_id": call["id"], "content": output[:12000]})

    return {"finished": False, "summary": "OpenAI-compatible agent loop ended without finish_repair."}


def _run_gemini_loop(
    api_key: str,
    model: str,
    system_prompt: str,
    user_prompt: str,
    toolkit: RepairToolkit,
    max_turns: int,
    requester: Any,
) -> dict[str, Any]:
    declarations = [
        {
            "name": t["name"],
            "description": t["description"],
            "parameters": t["parameters"],
        }
        for t in TOOL_DEFINITIONS
    ]
    contents: list[dict[str, Any]] = [{"role": "user", "parts": [{"text": user_prompt}]}]
    url = f"https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent?key={api_key}"

    for _ in range(max_turns):
        resp = requester(
            url,
            {},
            {
                "systemInstruction": {"parts": [{"text": system_prompt}]},
                "tools": [{"functionDeclarations": declarations}],
                "contents": contents,
            },
        )
        candidate = resp["candidates"][0]["content"]
        contents.append(candidate)
        fn_calls = [p["functionCall"] for p in candidate.get("parts", []) if "functionCall" in p]
        if not fn_calls:
            break
        fn_responses = []
        for fc in fn_calls:
            name = fc["name"]
            args = fc.get("args", {})
            if name == "finish_repair":
                return {
                    "finished": True,
                    "summary": args.get("summary", ""),
                    "root_cause": args.get("root_cause", ""),
                    "upstream_references": args.get("upstream_references", ""),
                }
            output = toolkit.execute(name, args)
            fn_responses.append(
                {"functionResponse": {"name": name, "response": {"output": output[:12000]}}}
            )
        contents.append({"role": "user", "parts": fn_responses})

    return {"finished": False, "summary": "Gemini agent loop ended without finish_repair."}


def attempt_deterministic_newpipe_upgrade(
    repo_root: Path,
    toolkit: RepairToolkit,
    latest_tag: str | None,
) -> dict[str, Any] | None:
    if not latest_tag:
        return None
    toml_rel = "nextplayer/gradle/libs.versions.toml"
    toml_path = repo_root / toml_rel
    if not toml_path.exists():
        return None
    text = toml_path.read_text(encoding="utf-8")
    match = re.search(r'(newpipeextractor\s*=\s*")([^"]+)(")', text)
    if not match:
        return None
    current_tag = match.group(2)
    if parse_semver_tuple(latest_tag) <= parse_semver_tuple(current_tag):
        return None

    updated = re.sub(
        r'(newpipeextractor\s*=\s*")[^"]+(")',
        rf"\g<1>{latest_tag}\g<2>",
        text,
        count=1,
    )
    toml_path.write_text(updated, encoding="utf-8")
    toolkit.edited_files.add(toml_rel)
    c1, _ = toolkit.gradle_runner("unit_and_lint")
    c2, _ = toolkit.gradle_runner("live_probe")
    if c1 == 0 and c2 == 0:
        return {
            "finished": True,
            "summary": f"Upgraded NewPipeExtractor from {current_tag} to {latest_tag}.",
            "root_cause": "Upstream YouTube extractor incompatibility resolved in newer NewPipeExtractor release.",
            "upstream_references": f"TeamNewPipe/NewPipeExtractor {latest_tag}",
        }
    return None


def rollback_edits(repo_root: Path, files: set[str]) -> None:
    if not files:
        return
    subprocess.run(
        ["git", "checkout", "--", *sorted(files)],
        cwd=str(repo_root),
        check=False,
    )


def render_release_notes(
    new_version_name: str,
    prev_version_name: str,
    root_cause: str,
    summary: str,
    upstream_refs: str,
    edited_files: list[str],
    probe_report_path: Path,
) -> str:
    probe_summary = "4K, HDR10, DASH manifest, multi-resolution, audio, and expired-URL recovery verified."
    if probe_report_path.exists():
        data = json.loads(probe_report_path.read_text(encoding="utf-8"))
        cats = data.get("categories", {})
        max_h = max((r.get("max_height", 0) for r in data.get("results", [])), default=0)
        probe_summary = (
            f"Live compatibility checks passed: standard_4k={cats.get('standard_4k')}, "
            f"hdr10_4k={cats.get('hdr10_4k')}, uhd_8k={cats.get('uhd_8k')} (max observed {max_h}p), "
            f"expired_url_recovery={data.get('expired_recovery_ok')}."
        )

    files_md = "\n".join(f"- `{f}`" for f in sorted(edited_files)) or "- None"
    return (
        f"## Next Player {new_version_name} (Autonomous YouTube Compatibility Repair)\n\n"
        f"### Compatibility Fix Summary\n{summary}\n\n"
        f"### Root Cause\n{root_cause}\n\n"
        f"### Upstream References\n{upstream_refs}\n\n"
        f"### Automated Verification\n"
        f"- `./gradlew ktlintCheck :feature:player:testDebugUnitTest`\n"
        f"- {probe_summary}\n"
        f"- Signed release APK (`release-with-debug-signing`, R8 minification + resource shrinking enabled)\n\n"
        f"### Modified Extractor Files\n{files_md}\n\n"
        f"### Rollback\nPrevious verified stable release `{prev_version_name}` remains published and intact.\n"
    )


def run_heal_pipeline(
    repo_root: Path,
    diagnosis_path: Path,
    config_path: Path,
    state_path: Path,
    lkg_path: Path,
    release_notes_path: Path,
    github_output_path: Path | None = None,
) -> int:
    diagnosis = json.loads(diagnosis_path.read_text(encoding="utf-8"))
    config = json.loads(config_path.read_text(encoding="utf-8"))
    state = json.loads(state_path.read_text(encoding="utf-8")) if state_path.exists() else {"attempts": {}}
    lkg = json.loads(lkg_path.read_text(encoding="utf-8")) if lkg_path.exists() else {}

    classification = diagnosis.get("classification", "EXTRACTOR_FAILURE")
    fingerprint = diagnosis.get("fingerprint", "unknown")

    def emit(key: str, value: str) -> None:
        if github_output_path:
            with github_output_path.open("a", encoding="utf-8") as fh:
                fh.write(f"{key}={value}\n")

    if classification != "EXTRACTOR_FAILURE":
        emit("repair_status", classification)
        emit("release_ready", "false")
        return 0

    safety = config.get("safety", {})
    allowed, reason = check_circuit_breaker(
        state=state,
        fingerprint=fingerprint,
        max_attempts=int(safety.get("max_repair_attempts_per_fingerprint", 2)),
        cooldown_hours=int(safety.get("cooldown_hours", 12)),
    )
    if not allowed:
        print(f"Circuit breaker halted repair: {reason}")
        emit("repair_status", "CIRCUIT_BREAKER_OPEN")
        emit("release_ready", "false")
        return 0

    research = gather_upstream_research(config.get("upstream_repos", []))
    toolkit = RepairToolkit(
        repo_root=repo_root,
        allowed_prefixes=tuple(safety.get("allowed_edit_prefixes", DEFAULT_ALLOWED_PREFIXES)),
        forbidden_substrings=tuple(safety.get("forbidden_path_substrings", DEFAULT_FORBIDDEN_SUBSTRINGS)),
    )

    repair_result: dict[str, Any] | None = None
    llm = detect_llm_provider()
    if llm:
        provider, api_key, model = llm
        print(f"Starting autonomous AI repair session via {provider} ({model})...")
        candidate = run_ai_repair_session(
            provider=provider,
            api_key=api_key,
            model=model,
            toolkit=toolkit,
            diagnosis=diagnosis,
            research=research,
            max_turns=int(safety.get("max_ai_turns", 18)),
        )
        if candidate.get("finished") and toolkit.edited_files:
            c1, _ = toolkit.gradle_runner("unit_and_lint")
            c2, _ = toolkit.gradle_runner("live_probe")
            if c1 == 0 and c2 == 0:
                repair_result = candidate
            else:
                rollback_edits(repo_root, toolkit.edited_files)
                toolkit.edited_files.clear()
        else:
            rollback_edits(repo_root, toolkit.edited_files)
            toolkit.edited_files.clear()
    else:
        print("No external LLM API key configured (ANTHROPIC_API_KEY / OPENAI_API_KEY / GEMINI_API_KEY / OPENROUTER_API_KEY).")

    if repair_result is None:
        deterministic = attempt_deterministic_newpipe_upgrade(
            repo_root=repo_root,
            toolkit=toolkit,
            latest_tag=research.get("latest_newpipe_tag"),
        )
        if deterministic is not None:
            repair_result = deterministic
        else:
            rollback_edits(repo_root, toolkit.edited_files)
            toolkit.edited_files.clear()

    if repair_result is None:
        fail_msg = (
            "Autonomous repair attempted but could not produce a verified passing fix"
            if llm
            else "No LLM API key configured and no newer passing NewPipeExtractor release available."
        )
        record_repair_attempt(state, fingerprint, "REPAIR_UNRESOLVED", fail_msg)
        state_path.write_text(json.dumps(state, indent=2), encoding="utf-8")
        emit("repair_status", "REPAIR_UNRESOLVED" if llm else "NEEDS_LLM_API_KEY")
        emit("release_ready", "false")
        return 0

    build_gradle = repo_root / "nextplayer/app/build.gradle.kts"
    old_code, old_name, new_code, new_name = bump_app_version(build_gradle)
    new_tag = f"v{new_name}"
    prev_tag = f"v{old_name}"

    toml_text = (repo_root / "nextplayer/gradle/libs.versions.toml").read_text(encoding="utf-8")
    np_match = re.search(r'newpipeextractor\s*=\s*"([^"]+)"', toml_text)
    lkg.update(
        {
            "version_code": new_code,
            "version_name": new_name,
            "newpipeextractor": np_match.group(1) if np_match else lkg.get("newpipeextractor"),
            "verified_at_utc": utc_now_iso(),
            "previous_stable_tag": prev_tag,
        }
    )
    lkg_path.write_text(json.dumps(lkg, indent=2), encoding="utf-8")

    record_repair_attempt(state, fingerprint, "REPAIRED", repair_result["summary"])
    state_path.write_text(json.dumps(state, indent=2), encoding="utf-8")

    notes = render_release_notes(
        new_version_name=new_tag,
        prev_version_name=prev_tag,
        root_cause=repair_result.get("root_cause", ""),
        summary=repair_result["summary"],
        upstream_refs=repair_result.get("upstream_references", ""),
        edited_files=sorted(toolkit.edited_files),
        probe_report_path=Path("/tmp/youtube-probe-verify.json"),
    )
    release_notes_path.parent.mkdir(parents=True, exist_ok=True)
    release_notes_path.write_text(notes, encoding="utf-8")

    emit("repair_status", "REPAIRED")
    emit("release_ready", "true")
    emit("new_tag", new_tag)
    emit("new_version_name", new_name)
    emit("new_version_code", str(new_code))
    emit("previous_tag", prev_tag)
    return 0


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--repo-root", default=".")
    parser.add_argument("--diagnosis", default="/tmp/youtube-diagnosis.json")
    parser.add_argument("--config", default=".github/youtube-self-heal/probe-config.json")
    parser.add_argument("--state", default=".github/youtube-self-heal/repair-state.json")
    parser.add_argument("--lkg", default=".github/youtube-self-heal/last-known-good.json")
    parser.add_argument("--release-notes", default="/tmp/RELEASE_NOTES.md")
    args = parser.parse_args()

    gh_out = os.environ.get("GITHUB_OUTPUT")
    return run_heal_pipeline(
        repo_root=Path(args.repo_root).resolve(),
        diagnosis_path=Path(args.diagnosis),
        config_path=Path(args.config),
        state_path=Path(args.state),
        lkg_path=Path(args.lkg),
        release_notes_path=Path(args.release_notes),
        github_output_path=Path(gh_out) if gh_out else None,
    )


if __name__ == "__main__":
    raise SystemExit(main())
