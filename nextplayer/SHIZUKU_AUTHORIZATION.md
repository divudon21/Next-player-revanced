# Shizuku Authorization

Next Player integrates `dev.rikka.shizuku:api` and `dev.rikka.shizuku:provider` (13.1.5) to request optional shell permission for HDR display assistance.

## Manifest Configuration

- Declares `moe.shizuku.manager.permission.API_V23`.
- Declares `moe.shizuku.client.V3_SUPPORT` (`true`) in `<application>` metadata for Shizuku Manager discovery.
- Registers `rikka.shizuku.ShizukuProvider` with authority `${applicationId}.shizuku`.

## Lifecycle

- `MainActivity.onCreate()` acquires a shared authorization handle via `ShizukuManager.initializeAuthorization()` and closes it in `onDestroy()`.
- `ShizukuAuthorization` in `ShizukuManager.kt` coordinates one `OnRequestPermissionResultListener`, one sticky `OnBinderReceivedListener`, and one `OnBinderDeadListener` while observers are active, without holding an `Activity` reference.
- Existing grants reported by `Shizuku.checkSelfPermission()` are reused immediately. Permission requests are guarded to one prompt per Shizuku binder session, and denied requests do not trigger loops.
- Grant state is never cached in app preferences; Shizuku remains the source of truth.
