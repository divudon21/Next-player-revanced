# Project Instructions

## Code Cleanliness & Comments Policy

- **Zero explanatory comments in code:** Never write `#`, `//`, `/* */`, KDoc, or any explanatory/narration comments in source code, scripts, XML, or build files. Keep every file strictly clean code with no inline commentary or "trash talk".
- **Strict scope:** Only modify what the user explicitly requests. Never alter unrelated existing code, upstream comments, or behavior outside the asked changes.

## UI & Animation Standards

- **Official Material 3 Expressive components only:** Do not hand-roll custom animation physics when Google's official `androidx.compose.material3` Expressive APIs (`ButtonGroup`, `ToggleButton`, `ButtonGroupDefaults`, `MotionScheme.expressive()`) provide the native component and motion behavior.
- **Formatting & verification:** Follow `.editorconfig` and `ktlint` rules (`ktlintCheck`), run relevant unit tests, and build `arm64-v8a` APKs when requested.
