---
paths:
  - "app/src/main/res/values*/**"
---

# String resources

- A string added, renamed or removed in one locale changes in all four:
  `values`, `values-cn`, `values-es`, `values-fr-rCA`.
- If you cannot translate a string well, add your best translation and list the
  key in your report so a speaker can review it. Do not leave a locale missing a key.
- Keep format arguments (`%1$s`, `%d`) identical in number and order across locales.
- Do not reword an existing string as a side effect of another change.
