# ADR 0001: Adopt modern MVVM with a single-state-holder contract, starting with the MainActivity shell

## Status

**Accepted** — 2026-06-12 (Decision #1 revised 2026-07-04)

Supersedes the abandoned work on branch `mvvm-refactor-asu2025F`.

## Context

`MainActivity.kt` is a 673-line god class. All app-level state — theme,
language, device name, auto-finish, save folder, onboarding flag, current
screen, a server-restart counter — lives as `remember`/`rememberSaveable`
variables inside `setContent {}`, read from and written to SharedPreferences
directly in composable lambdas. The file also contains the entire NavHost
(`BottomNavApp`, an 8-callback parameter list), deep-link parsing that
re-executes on every recomposition, locale switching, server-restart side
effects, and a 163-line `ConversationChatScreen` that reaches into the
`GlobalApp.GlobalUserRepo` static. It carries a live bug: the
`chatScreen/{ip}` route is registered twice (only the first, less safe copy
is reachable).

The consequences are concrete:

- **Untestable.** No app-level logic can be unit-tested; the project's only
  JVM test is a placeholder. State transitions can only be verified by
  installing on a physical device.
- **No layer boundary.** Persistence I/O, navigation decisions, and network
  side effects (device-name broadcast to peers via an *unstructured*
  `CoroutineScope(Dispatchers.IO).launch`) are interleaved with rendering.
- **Inconsistent screen architecture.** The 12 existing ViewModels share a
  healthy `MutableStateFlow` + `asStateFlow()` habit, but there is no
  contract: some expose one model, some expose five loose StateFlows
  (`SettingsScreenViewModel`); one-shot events (toasts) are fired directly
  from composables; nothing uses lifecycle-aware collection even though
  `lifecycle-runtime-compose` is already a dependency.

A previous attempt (branch `mvvm-refactor-asu2025F`, Dec 2025–Apr 2026)
moved MainActivity's state into a `MainViewModel` + `MeshUiState` + sealed
`MeshUiEvent`. The *direction* was right and validated this ADR's approach,
but the execution failed review: roughly half of `MeshUiState` is dead
(never read), several events are no-ops or never dispatched, the god class
itself (NavHost, duplicate route, `ConversationChatScreen`) was untouched,
an unused `autoFinish` parameter was threaded through three composables
purely to fix a compile error, and it introduced two behavior regressions
(notification permission-skip heuristic; `RequestPermissionsScreen` moved
inside `key(localeState)` so it re-runs on language change). The branch is
also based behind the Debug-build/Timber merge (#41).

Finally, the constraint that shapes the *choice of contract* below: the
team's stated goal is **easy onboarding and maintenance by rotating
contributors**. Whatever pattern we adopt must be small to teach,
discoverable in the IDE, and conformant with current official Android
guidance rather than a bespoke local dialect.

## Decision

### 1. One modern-MVVM single-state-holder contract for all ViewModels

Every screen ViewModel (new or migrated) follows a single contract, defined
once in `com/greybox/projectmesh/arch/StateViewModel.kt` (~20 lines, one type
parameter, no library dependency):

- **One `@Immutable` state class per screen**, exposed as a single
  `StateFlow<S>` via `StateViewModel<S>`. No loose parallel StateFlows.
- **Plain public methods** (`setTheme(...)`, `connectWifi(...)`) are the only
  entry points for state changes; each produces the next immutable state via
  a `setState { copy(...) }` reducer (`MutableStateFlow.update` — an atomic
  compare-and-swap loop, so reducers must be pure and free of side effects).
- **One-off signals are modeled as state**: a nullable
  `userMessage: UserMessage?` field plus an `onUserMessageShown()` clearing
  method, rendered by a `LaunchedEffect` keyed on the message id. Never
  `Channel`/`SharedFlow` for one-off events.
- **The single `userMessage` slot is last-writer-wins by design**: a second
  message set before the first is shown replaces it, and the clearing method
  clears whatever is current. This coalescing is acceptable for toasts. Any
  screen that ever needs guaranteed *sequential* delivery upgrades that
  screen to a `List<UserMessage>` queue consumed head-first (the shape in
  the official UI-events guidance) — it does not reach for a `Channel`.
- **Initial state is seeded synchronously** when a synchronous source of
  truth exists: repositories expose `StateFlow`s, so `init`'s first statement
  seeds from their `.value`s *before* launching any mirror `combine`. The
  first composition frame reads `state.value` ahead of the collector
  coroutine's first dispatch, so an unseeded default would flash for one
  frame (e.g. onboarding shown to an existing user).
- **Lifecycle-aware collection**: UI collects with
  `collectAsStateWithLifecycle()`; derived hot flows use
  `stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)`.

This is the contract the Now in Android reference app uses — plain methods
over a single immutable `UiState`, no Intent catalogue, no effect Channel —
so it conforms to, rather than deviates from, the reference architecture
this project benchmarks against.

We deliberately **reuse** the existing `ViewModelFactory` (Kodein DI +
`SavedStateHandle`) and Kodein wiring conventions from `GlobalApp.di` —
no new DI framework, no architecture library dependency.

### 2. An app-shell `AppViewModel`, scoped to what the shell renders

MainActivity's state moves into `app/AppViewModel.kt` holding **only**
app-shell concerns: `hasRunBefore`, theme, language code, device name,
`startDestination`. Mesh-network state explicitly does *not* belong here —
that is `HomeScreenViewModel`'s job (the previous attempt duplicated it
into the app-level state, where it was never rendered).

Deep links are parsed **once in `onCreate`** into a typed `DeepLink` value
(Android `Intent` never enters the ViewModel), fixing the
parse-on-every-recomposition behavior. `startDestination` is backed by
`SavedStateHandle`, so it survives process death as `rememberSaveable` did.

### 3. Preferences behind a repository

A `SettingsRepository` (interface + SharedPreferences-backed impl,
registered in `GlobalApp.di`) becomes the single owner of both prefs files
(`"settings"` and `"project_mesh_prefs"` — kept separate; merging would
re-trigger onboarding for existing installs). It exposes `StateFlow`s, so
`AppViewModel` and screen ViewModels observe the same source of truth.
**This is what eliminates MainActivity's 8-callback parameter list**:
Settings writes to the repository; the app shell observes it. No
Settings→Main callbacks.

### 4. Decompose the god class mechanically, then migrate two reference screens

- NavHost extracted to `navigation/AppNavHost.kt` (signature:
  `(di, startDestination, onAppIntent)`); the duplicate `chatScreen/{ip}`
  route is deleted, keeping the safer guarded body; the route still handles
  both IPv4 and conversation IDs (it must stay one route).
- `ConversationChatScreen` moves to `messaging/ui/screens/`, swapping the
  `GlobalApp.GlobalUserRepo` static for the existing DI binding.
- Locale switching moves to `util/LocaleUtil.kt`, keeping the current
  (deprecated but working) `resources.updateConfiguration` + `key(locale)`
  mechanism; `AppCompatDelegate.setApplicationLocales` is follow-up work
  because it requires changing the Activity base class and theme.
- **Settings** and **Home** are migrated to the `StateViewModel` contract
  as the two reference examples: Settings demonstrates prefs-backed state
  plus user messages modeled as state (and absorbs the device-name network
  broadcast into structured `viewModelScope` concurrency); Home demonstrates
  collecting an external hot flow (`node.state`) into UiState. Together they
  cover the patterns every remaining screen needs.
- Remaining screens (Network, Receive, Send/SelectDestNode, Chat, Ping,
  Log, Onboarding) migrate in follow-up PRs, one each. (All migrated by
  2026-12-08. Send and SelectDestNode were then removed: files are sent from
  the chat.)

### 5. Tests are part of the definition of done

`kotlinx-coroutines-test` and `mockk` are added (test scope only) with unit
tests for `AppViewModel` and the Settings ViewModel, plus a
`FakeSettingsRepository`. State transitions are pure reducers behind plain
methods, so each is unit-testable against a fake repository; the
synchronous-seed rule is itself testable (state reflects repository values
without advancing the test dispatcher). The previous attempt's `autoFinish`
dead-parameter chain is what happens when "it compiles" is the only
checkpoint; each implementation step ends with a build **and** an on-device
smoke test (physical device — the emulator cannot run Wi-Fi P2P; test
devices 192.168.0.99/.98 cover chat paths).

The Phase 1 plan that sequenced this work is retired.

## Alternatives considered

1. **Continue the `mvvm-refactor-asu2025F` branch.** Rejected. Right shape,
   but repairing it costs more than redoing it: dead state, no-op events,
   two behavior regressions, the god class left intact, and a stale base
   that conflicts with the 32-file Debug/Timber merge. Its two reusable
   ideas (the second prefs-file DI binding; the sealed-event dispatch
   shape) informed this design. The branch is kept as reference until
   Phase 1 lands, then deleted.
2. **Status quo (per-screen MVVM, no contract).** Rejected. It leaves
   app-level state untestable in the composable tree, and screen
   architecture keeps diverging (one model vs. five StateFlows vs. logic
   in composables).
3. **A bespoke MVI contract** — `MviViewModel<S, I, E>` (three type
   parameters), a sealed `Intent` catalogue per screen dispatched through a
   single `onIntent` entry point, and one-off `Effect`s delivered through a
   buffered `Channel`. Rejected, for two reasons:
   - *The `Intent` catalogue is reification without an interpreter.* A
     sealed `Intent` type is a defunctionalized encoding of method calls —
     every mutation becomes a data value dispatched through one `when`.
     That transformation pays off when something *interprets* the reified
     values: logging middleware, replay, time-travel debugging. We have
     none and plan none, so the project would pay the command pattern's
     indirection cost (a per-screen sealed catalogue to author, read, and
     maintain; a 3-type-parameter generic base to learn) for no benefit.
     Plain public methods are the direct style: discoverable via IDE
     autocomplete, smaller to teach, individually testable.
   - *`Channel` one-off effects are edge-triggered delivery at a boundary
     where the consumer detaches.* An effect emitted while the UI is
     backgrounded (no collector attached) can be dropped — at-most-once
     semantics — leaving the UI inconsistent. Google's architecture
     guidance treats `Channel`/`SharedFlow` one-off UI events as an
     antipattern for this reason and recommends reducing events to state.
     State is level-triggered: re-observable on reconnect, which is
     precisely what a configuration change is.
4. **Adopt an MVI library (Orbit MVI, MVIKotlin).** Rejected. The project
   pins dependencies tightly (Kotlin 1.9.0, Compose BOM 2023.08.00); the
   contract we need is ~20 lines and owning it keeps the DI/factory
   conventions untouched.
5. **Split the app shell into multiple ViewModels (SettingsVM +
   NetworkVM at the activity level).** Rejected for the shell: the shell
   renders only theme/locale/onboarding/start-destination; network state
   already has a home in `HomeScreenViewModel`. (This was the open
   question flagged in the retroactive design doc — answered here by
   scoping the app-level state down instead of splitting it up.)
6. **`List<UserMessage>` queue as the default message shape.** Deferred.
   The queue is the official guidance's general shape, but every current
   producer is a fire-and-forget toast where coalescing is harmless; the
   single slot is less code at every call site. The queue is the documented
   per-screen upgrade path if a real sequential-delivery need appears.

## Consequences

**Positive**
- App-level logic (deep links, onboarding, restart, settings propagation)
  becomes JVM-unit-testable for the first time.
- Every screen converges on one enumerable, documented pattern; new
  contributors copy Settings or Home instead of inventing a variant. The
  onboarding surface is small: one type parameter, no per-screen sealed
  catalogue, mutations discoverable via autocomplete.
- Guaranteed one-off-message delivery across lifecycle changes (the toast
  survives backgrounding and shows exactly once, keyed by message id).
- Fixes real bugs in passing: duplicate route (crash-path body), unstructured
  broadcast coroutine, per-recomposition deep-link parsing, the
  `"System"`/`"en"` default-language mismatch.
- Lifecycle-aware collection stops flow collection while backgrounded.
- Conformance with current official guidance and the Now in Android
  reference architecture, instead of a bespoke local dialect.

**Negative / accepted costs**
- No single enumerable `when (intent)` per screen. Mitigation: all
  mutations remain public methods on one ViewModel — enumerable via the
  class's public API, individually testable.
- Last-writer-wins message coalescing (accepted for toasts; upgrade path
  documented above and in the `StateViewModel` KDoc).
- Two new test-only dependencies (`kotlinx-coroutines-test`, `mockk`) —
  additions, not version bumps.
- A transition period where migrated (Settings, Home) and unmigrated
  screens coexist with different patterns. Mitigated by the per-screen
  follow-up PR queue.
- Auto-finish now takes effect immediately on pending transfers (was:
  effectively frozen until recomposition) — a behavior change that matches
  the setting's name.

## References

- Decision #6 of the retired Phase 1 plan (deep-link conversation-ID
  validation), which refines Decision 2's deep-link handling, is explained in
  the KDoc on `AppViewModel.applyDeepLink`. Decision #7 (synchronous
  initial-state seed) is part of Decision 1 above.
- Branch under critique: `mvvm-refactor-asu2025F` (commits `36acf162`,
  `1c3edbdb`, `669f57ed`)
- Project conventions: DI registration in `GlobalApp.di`, no main-thread
  I/O, single `chatScreen/{ip}` route, four-locale strings rule
- Google, *Android Developers* — "UI events" / "UI layer" guidance
  (one-off ViewModel events as an antipattern; reduce events to state)
- Now in Android — Architecture Learning Journey
