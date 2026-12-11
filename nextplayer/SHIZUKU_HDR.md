# Shizuku HDR Assistance

Optional Shizuku integration provides best-effort OEM HDR display assistance when playing PQ/ST2084 or HLG video content. When Shizuku is unavailable, stopped, or unauthorized, playback continues normally with native `SurfaceView` rendering.

## Architecture

- **Format Detection (`HdrFormat.kt`, `PlayerService.kt`)**: Observes `videoFormat.colorInfo` from ExoPlayer `AnalyticsListener` events and publishes `nextplayer.hdr_video` state via `MediaSession` extras.
- **Window Hints (`PlayerActivity.kt`)**: Requests HDR window color mode on API 26+ and `Window.setDesiredHdrHeadroom()` on API 35+ during active HDR playback, restoring defaults on pause, stop, SDR playback, or backgrounding.
- **Privileged Shell Execution (`ShizukuManager.kt`, `HdrShellService.kt`, `IHdrShell.aidl`)**: Runs serialized shell commands through a Shizuku `UserService` with a 5-second watchdog, updating `global/hdr_enhancer_app_list` and supported OEM display properties.
- **Restoration Journal**: Records previous setting values in `hdr_restore` `SharedPreferences` prior to modification and restores them on playback stop, activity destruction, or subsequent authorized connections.
