# Autonomous YouTube Compatibility Self-Healing Architecture

## Overview

This directory and `.github/scripts/` + `.github/workflows/youtube-self-heal.yml` implement Next Player's continuous YouTube monitoring, classification, research, autonomous code repair, verification, and release automation pipeline.

## Components

1. **Live JVM Compatibility Probe (`YoutubeLiveCompatibilityProbeTest.kt`)**
   - Gated behind `-Dyoutube.live.probe=true` (skipped automatically during standard offline PR builds).
   - Executes against real YouTube endpoints using Next Player's production `NewPipeYoutubeMediaResolver`, `YoutubeInnerTubeParser`, `YoutubeDashManifestBuilder`, `YoutubeStreamHeaders`, `YoutubeStreamRepository`, `YoutubeErrorMapper`, and Media3 `DashManifestParser`:
     - Video & audio stream extraction
     - Multi-resolution & multi-codec checks (`>= 2` heights, `>= 2160p` 4K, `4320p` 8K where served)
     - HDR10 (`ST2084`) metadata, CICP DASH signaling, and `Role="main"` verification
     - Live HTTP `Range: bytes=0-65535` checks against actual video, audio, and HDR10 stream URLs
     - Expired URL (`HTTP 403`) detection, cache invalidation, and fresh URL re-extraction

2. **Outage vs. Bot-Challenge vs. Extractor Diagnosis (`.github/scripts/youtube_monitor_probe.py`)**
   - Cross-checks live YouTube reachability (`generate_204`, `oembed`) and correlates upstream commits (`TeamNewPipe/NewPipeExtractor`, `yt-dlp/yt-dlp`, `yuliskov/MediaServiceCore`).
   - Classifies runs into:
     - `HEALTHY`: No changes made.
     - `EXTERNAL_OUTAGE`: YouTube-side 5xx/network outage; no code edits made.
     - `BOT_CHALLENGE_DATACENTER`: Datacenter IP bot/CAPTCHA gate without extractor regressions; no code edits made.
     - `EXTRACTOR_FAILURE`: Genuine extractor/signature/client/HDR10 regression; triggers repair.

3. **Autonomous Research, AI Repair & Rollback Protection (`.github/scripts/youtube_ai_healer.py`)**
   - Protected by a failure-fingerprint circuit breaker (`repair-state.json`) and last-known-good state record (`last-known-good.json`).
   - Enforces a strict edit allowlist (`nextplayer/gradle/libs.versions.toml` and `nextplayer/feature/player/.../youtube/`), blocking changes to workflows, keystores, signing config, and unrelated player files.
   - Supports agentic LLM tool-use loops (`ANTHROPIC_API_KEY`, `OPENAI_API_KEY`, `OPENROUTER_API_KEY`, or `GEMINI_API_KEY`) plus deterministic verified `NewPipeExtractor` upgrades when a newer release passes `ktlintCheck`, unit tests, and the live probe.
   - Rolls back edits automatically if verification fails; never publishes an unverified build.

4. **Pre-Release Verification & Signed APK Release (`.github/workflows/youtube-self-heal.yml` & `.github/workflows/build-apk.yml`)**
   - Runs `ktlintCheck`, full Gradle unit tests, `androidTest` compilation, live YouTube probe re-verification, `assembleRelease-with-debug-signing` (R8 minification + resource shrinking enabled), `apksigner verify` across all 4 ABI APKs, version bump (`v1.0.x`), tag protection (never overwriting existing stable tags), and GitHub Release publishing.

## External Credentials & Operational Notes

- **Immediately operational with `GITHUB_TOKEN`**: Scheduled live probe every 6 hours, outage/bot/regression classification, upstream research, deterministic verified `NewPipeExtractor` upgrades, full regression & APK builds, and deduplicated failure issue reporting.
- **Required for full AI code synthesis on novel extractor breakages**: Add one repository secret in GitHub Settings -> Secrets and variables -> Actions: `ANTHROPIC_API_KEY`, `OPENAI_API_KEY`, `OPENROUTER_API_KEY`, or `GEMINI_API_KEY` (optional variable `YOUTUBE_HEAL_MODEL`).
- **Optional for datacenter IP bot challenges**: Add `YOUTUBE_COOKIES` secret if YouTube restricts GitHub Actions runner IPs.
