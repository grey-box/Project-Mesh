# Contributing

Project Mesh is built largely by rotating student teams, so the next person to
read your work has probably never met you. This page covers how a change gets into
`main` and how to leave the project understandable.

## New here?

1. Follow [Getting Started](README.md#getting-started) exactly as written, on two
   phones.
2. Read [ARCHITECTURE.md](ARCHITECTURE.md), and keep [GLOSSARY.md](GLOSSARY.md)
   open beside it.
3. Read `StateViewModel`, then `SettingsScreenViewModel` and its test. Every
   screen follows that pattern, and
   [ADR 0001](docs/adr/0001-modern-mvvm-ui-architecture.md) explains why.
4. **Make your first pull request a fix to these docs.** Write down whatever was
   wrong, missing or confusing on the way here. You will stop noticing it within a
   week, and nobody else can see it.

## Making a change

1. Branch from `main`.
2. Follow [AGENTS.md](AGENTS.md). Its principles and hard rules apply to people as
   much as to coding agents.
3. Run what CI runs:

   ```bash
   python3 scripts/check_docs.py
   ./gradlew :app:testDebugUnitTest :app:assembleDebug
   ```

4. Try it on real phones, from more than one manufacturer if you can. Wi-Fi
   behaviour differs between them, and no automated test covers the mesh.
5. Open a pull request into `main`. Say what you tested, on which phones, and what
   you could not test.

Merging needs two approvals and a green `gate` check. If `gate` fails on a test,
the `unit-test-report` attached to the CI run shows which one. Every successful
run also attaches a debug APK, so reviewers can install your change without
building it. The `lint` job only reports and never blocks a merge.

## Writing for the people who use the app

- Keep the language simple. The app should feel like a communication tool, not a
  network administration console. Nobody should need to know what a client or a
  server is to send a message.
- Keep what works and what is planned visibly separate, in the app and in the
  README.

## Where to write things down

Docs go stale when they repeat something that changes elsewhere. Before writing a
sentence, find its home:

| What you know | Where it goes |
| --- | --- |
| What a piece of code does | The code and its KDoc |
| Why we chose one approach over another | A new ADR in `docs/adr/` |
| A rule everyone must follow | A test or lint check if possible, otherwise `AGENTS.md` or `.claude/rules/` |
| How the parts fit together | `ARCHITECTURE.md` |
| What a word means | `GLOSSARY.md` |
| What is broken, planned or half done | A GitHub issue |
| What you changed and how you tested it | The pull request |
| Research, meeting notes, team matters | Notion |

Then:

- **Update the doc in the same pull request as the code.** A separate docs task
  does not get done.
- **Delete a doc nobody maintains.** A wrong doc costs more than a missing one, and
  git keeps the old version.
- **Name files, classes and functions in backticks.** CI fails when one of those
  names no longer exists, which is how we find out a doc is stale. Do not link to
  line numbers or paste code.
- **Leave out status and dates.** "Not migrated yet" is wrong as soon as someone
  migrates it.

### Adding an ADR

Write one when the decision is hard to reverse, would puzzle someone who was not
there, and had real alternatives. Copy the headings from an existing one and use
the next number. Do not rewrite an accepted ADR when the decision changes: write a
new one, and mark the old one as superseded by it.

## Reporting bugs

Open an [issue](https://github.com/grey-box/Project-Mesh/issues) with the phone
model, the Android version, what you did, and what happened. Remove names and
addresses from any log you attach.
