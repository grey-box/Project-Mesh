---
paths:
  - "app/src/test/**"
  - "app/src/androidTest/**"
---

# Tests

`AppViewModelTest` is the reference suite.

- A unit test lives in the same package as the class under test. Shared test
  utilities go in `com.greybox.projectmesh.testutil`.
- Every ViewModel test declares `@get:Rule val mainDispatcherRule = MainDispatcherRule()`.
- One behaviour per test, named in backticks as a sentence.
- Each test builds its own ViewModel and test doubles. No shared mutable state.
- Use mockk for test doubles. For settings, bind the existing
  `FakeSettingsRepository`: tests read writes back through its flows.
- Seed tests pass non-default values, and assert without advancing the
  dispatcher, so only the synchronous seed can make them pass.
- Prove each new test can fail: break the behaviour, watch it go red, restore it.
- Never delete, `@Ignore` or loosen an assertion to get a green run. If a test is
  wrong, say why in the change description.
- Instrumented tests need a physical device. If none is attached, say they were
  not run.
