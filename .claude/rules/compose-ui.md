---
paths:
  - "app/src/main/java/**/views/**"
  - "app/src/main/java/**/components/**"
  - "app/src/main/java/**/ui/**"
  - "app/src/main/java/**/navigation/**"
  - "app/src/main/java/**/MainActivity.kt"
---

# Compose UI

- Collect ViewModel state with `collectAsStateWithLifecycle()`, not `collectAsState()`.
- Composables render state and call ViewModel methods. No preferences, database,
  network or `GlobalApp` statics inside a composable.
- Hoist state: a reusable composable takes values and lambdas, not a ViewModel.
- Show a one-off message with a `LaunchedEffect` keyed on the message id, then
  call the ViewModel's `onUserMessageShown()`.
- No hardcoded user-facing text. Use `stringResource`, and add the string to all
  four locale files.
- Previews are parameterless top-level `@Composable` functions.
- Navigation routes live in `navigation/`. `chatScreen/{ip}` stays a single route
  for both IPv4 addresses and conversation IDs.

## Accessibility

A screen reader must get the same information a sighted user does.

- Icons and images that carry meaning need a `contentDescription`. Decorative ones pass `null`.
- State shown only by colour or a dot also needs a `stateDescription`.
- Section titles are marked `heading()`. Status that updates on its own uses `liveRegion`.
- Layouts must survive the largest system font scale without clipping.
- `AccessibilitySemanticsTest` (instrumented) pins these properties. If you change
  a composable it covers, update the test in the same change.
