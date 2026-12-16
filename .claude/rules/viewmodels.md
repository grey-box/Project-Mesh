---
paths:
  - "app/src/main/java/**/*ViewModel.kt"
  - "app/src/main/java/**/arch/**"
---

# ViewModels

The contract is ADR 0001 and the KDoc on `arch/StateViewModel.kt`. Copy
`SettingsScreenViewModel` (preferences plus user messages) or
`HomeScreenViewModel` (collecting an external hot flow) rather than inventing a
variant.

- Extend `StateViewModel<S>` with one `@Immutable` data class `S`. No loose parallel `StateFlow`s.
- State changes only through public methods that call `setState { copy(...) }`.
  Reducers are pure: side effects go before or after `setState`, never inside it.
- One-off signals are state: a nullable `userMessage: UserMessage?` plus an
  `onUserMessageShown()` method. Never `Channel` or `SharedFlow`.
- When state mirrors a repository, the first statement of `init` seeds it
  synchronously from the repository flows' `.value`, through the same mapping
  the mirror uses. Otherwise the default state flashes for one frame.
- Derived hot flows use `stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)`.
- I/O runs on `Dispatchers.IO` inside `viewModelScope`. A bare
  `viewModelScope.launch` runs on Main.
- Constructor shape is `(di: DI, savedStateHandle: SavedStateHandle)`, with
  dependencies resolved `by instance()`. Android types (`Intent`, `Context`,
  `Activity`) do not enter a ViewModel.
- Only state the screen renders belongs in `S`. A field nothing reads is dead; delete it.
- A new or migrated ViewModel ships with a unit test in the same package under `app/src/test`.
