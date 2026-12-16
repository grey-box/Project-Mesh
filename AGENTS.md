# Project Mesh

Android app (Kotlin, Jetpack Compose) that lets phones chat and send files over
a local mesh with no internet connection. Single Gradle module, `:app`. The mesh
only works on physical devices, never the emulator.

These are the rules for changing this repository. They apply to people and to
coding agents.

## Commands

```bash
./gradlew :app:testDebugUnitTest                              # all JVM unit tests - the gate
./gradlew :app:testDebugUnitTest --tests '*AppViewModelTest'  # one class
./gradlew :app:assembleDebug                                  # build the debug APK
./gradlew :app:connectedDebugAndroidTest                      # instrumented; needs an attached device
python3 scripts/check_docs.py                                 # docs refer only to things that exist
```

## Read before touching

| Area | Read |
| --- | --- |
| How a message, a file or a peer moves through the app | [ARCHITECTURE.md](ARCHITECTURE.md) |
| A word you are unsure of, or a new name | [GLOSSARY.md](GLOSSARY.md) |
| Screens, ViewModels, `MainActivity` | [ADR 0001](docs/adr/0001-modern-mvvm-ui-architecture.md) |
| `mesh/`, staying connected in the background | [ADR 0002](docs/adr/0002-foreground-service-holds-the-mesh-link.md) |
| Any file an area rule covers | The matching file in `.claude/rules/` |
| Branches, pull requests, where a doc belongs | [CONTRIBUTING.md](CONTRIBUTING.md) |

`.claude/rules/` holds the detailed standard for each area, and the `paths:` list
at the top of each file says what it covers. Claude Code loads the matching file
by itself. With any other tool, open it.

## Principles

- Name the state or data shape before writing logic. No combination of fields
  should describe a state that cannot happen.
- Match the nearest existing example instead of inventing a pattern:
  `SettingsScreenViewModel`, `HomeScreenViewModel`, `AppViewModelTest`.
- Subtract first. Dead fields, duplicate paths and old routes are deleted, not
  left beside the new code.
- Reproduce a bug before fixing it: a failing unit test, or exact on-device
  steps when no test can reach it. A fix with no reproduction is a guess.
- Fix at the cause. No null check at the crash site, no `try/catch` around a
  symptom, no delay.
- Do the task that was asked. Note nearby problems instead of fixing them in
  the same change.
- Work in units that each end green. Split a migration or sweep into steps and
  run the gate after each one, not once at the end.
- A claim needs evidence: the command and its real output. Anything involving
  the mesh, transfers, permissions or notifications cannot be confirmed without
  a device, so say it is unverified and list the on-device steps.
- Check facts, ask about preferences. If reading the code or running something
  answers the question, do that. Ask only for product or preference calls, and
  for anything under Hard rules.
- Say no when no is the answer. Push back on a request or an approach that
  does not earn its place, with the reason, instead of agreeing by default.
- Comments explain a non-obvious why. Do not narrate what the code does or
  what the change was.
- A change that makes a doc false fixes that doc in the same pull request.
- The second time the same instruction is needed, encode it as a hook, lint
  rule or test instead of more text here.

## Hard rules

- Agents commit or push only when the user asks.
- Ask before adding a dependency, changing a Room schema, or changing
  behaviour the request did not mention. Never bump a dependency version as a
  side effect.
- Never rename or merge a preferences key or prefs file. Existing installs would
  lose settings or re-run onboarding.
- Never delete, `@Ignore` or loosen a test to get a green run, add `@Suppress`,
  or regenerate a lint baseline.
- Every user-facing string goes through `stringResource` and exists in all four
  locales: `values`, `values-cn`, `values-es`, `values-fr-rCA`.
- Bytes from a peer or an Intent are untrusted. Parse them once into a type at
  the boundary.
- Nothing personal (peer addresses, device names, file names) is logged at WARN
  or ERROR.
