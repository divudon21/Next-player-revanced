# Runtime decoder switching

NextPlayer uses nextlib's `DecoderManager` on one `ExoPlayer`. Video and audio choices are
independent and stored in each `MediaItem`. New items default to `AUTO`; returning to an
existing playlist item restores its saved choices. Metadata updates preserve those choices.
The video overlay offers HW (`HARDWARE`, all Android system codecs), HW+ (`HW_PLUS`,
FFmpeg extraction with system decoding), and SW (`FFMPEG`). Audio offers HW and SW.
The app owns these modes and maps system decoding to NextLib's `SYSTEM` mode; Android
software MediaCodec implementations are included in HW. The old `SOFTWARE` metadata
value is read as HW.
Automatic selection stays internal; controls show the initialized decoder category and
show “-” while that category is unknown.

```kotlin
val decoderManager = DecoderManager()
val renderersFactory = NextRenderersFactory(context).setDecoderManager(decoderManager)
val player = ExoPlayer.Builder(context).setRenderersFactory(renderersFactory).build()
decoderManager.attach(player)
```

Before releasing the player, call `decoderManager.detach()`.

`PlayerService` sends selections to nextlib and reads requested modes from `videoMode` /
`audioMode`. It publishes `activeVideoMode` / `activeAudioMode` and recovery state through
MediaSession extras. `PlayerActivity` receives `onExtrasChanged` and passes the state to
Compose, so a dialog or decoder label can update without a playback-state event. Existing
session extras, such as skip-silence state, are preserved.

`videoDecoderMode` and `audioDecoderMode` in media metadata store requested modes, including
`AUTO`, rather than the active decoder category. The shared selection path updates them for
both user selections and fallback retries. On media transitions the service restores the
saved modes and starts fresh recovery attempts. Choices stay within the current playlist;
they are not saved to the media database.

Adding a local subtitle copies that metadata into a new item, inserts it after the current
item, seeks to it, then removes the old item. This recreates only the current source, while
preserving position, playback intent, and the original shuffle order. `replaceMediaItem`
alone can reuse a source without loading new subtitle configurations. Resume metadata also
uses the current playback position.
Nextlib also restores active modes from successful decoder reuse evaluations: a renderer can be
disabled and enabled again without initializing a new codec.

NextPlayer owns the fallback policy. Video starts with HW in AUTO. Decoder and progressive
parser failures share one retry policy per playlist item. A failed decoder is skipped until
the user selects it again or opens another item.

| Failed video mode | Automatic retry |
| --- | --- |
| HW | HW+ if available, otherwise SW |
| HW+ | HW if it has yet to fail, otherwise SW |
| SW | HW if it has yet to fail |
| No retry left | Player error dialog |

The last working mode takes precedence when it is still available. An early failure after
a manual switch shows the unsupported mode. Acknowledging or dismissing that message starts
the retry, and subsequent attempts run automatically. Video retries below five seconds restart
at zero. Later retries preserve playback position, and all retries preserve playback intent
and playlist order.

Audio uses independent HW/SW recovery. Missing tracks do not trigger fallback. I/O and unrelated
playback errors use the normal player error dialog.
