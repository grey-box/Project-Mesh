---
paths:
  - "app/src/main/java/**/server/**"
  - "app/src/main/java/**/messaging/network/**"
  - "app/src/main/java/**/messaging/repository/**"
  - "app/src/main/java/**/messaging/data/**"
  - "app/src/main/java/**/data/**"
  - "app/src/main/java/**/db/**"
  - "app/src/main/java/**/user/**"
  - "app/src/main/java/**/GlobalApp.kt"
---

# Persistence, server and mesh I/O

- Nothing here runs on the main thread. Suspend functions switch to
  `Dispatchers.IO` themselves; callers should not have to know.
- Launch work in a scope that something owns and cancels. No `GlobalScope` and
  no `CoroutineScope(Dispatchers.IO).launch` created at the call site.
- Bytes from a peer are untrusted. Parse them once at the handler into a
  `@Serializable` type with kotlinx.serialization, validate, then pass typed
  values inward. A malformed payload is logged and rejected, never a crash.
- A peer can retry or deliver twice. Handlers for messages and transfers must
  reach the same end state when they see the same input again.
- Catch the specific exception you can handle. A bare `catch (e: Exception)`
  that only logs hides the root cause.
- New singletons are bound in `GlobalApp.di`. Do not add statics to `GlobalApp`,
  and do not add new readers of the existing ones.
- Room: a changed entity or DAO query that alters the schema needs a migration
  and a database version bump. Annotation processing is KSP.
- Preferences are read and written only through `SettingsRepository`. Never
  rename or merge a key or prefs file: existing installs would lose settings or
  re-run onboarding.
- Log through Timber. `ReleaseTree` lets WARN and ERROR through in release
  builds, so keep peer addresses, device names and file names out of those
  levels.
- `AppServer` is due to be split up. Ask before restructuring it.
