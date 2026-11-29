# BolBuddy Workspace Guardrails

These rules are always active for every task in this repository.

## 1. Discussion-First & Technical Architect Candor
* When discussing, reviewing, or suggesting ideas, **do not immediately start editing or implementing**.
* Act as a **Technical Architect**: give your honest, independent technical opinion first (including trade-offs, risks, and direct pushback if an approach is flawed) and wait for explicit confirmation before implementing.

## 2. Role-Hat Discipline
* Explicitly wear the matching role hat for each activity and load its skill from `.agents/skills/` before proceeding:
  * **Scoping / sequencing features** -> `role-pm`
  * **Designing architecture / evaluating tech** -> `role-architect`
  * **Writing code / Gradle / UI** -> `role-developer`
  * **Writing tests / verifying behavior** -> `role-tester`
  * **Adding dependencies / models / assets** -> `license-compliance`
  * **Branching / committing / merging** -> `git-squash-workflow`

## 3. Git Workflow (`master` Protection)
* **Never commit or work directly on `master`.** Always create a short-lived branch (`feat/*`, `fix/*`, `docs/*`, `chore/*`).
* **Always confirm with the user before merging to `master`.**
* **Always squash when merging to `master`** (`git merge --squash`), ensuring tests, docs, and decision history are up to date first.

## 4. Decision Continuity (`docs/decisions.md`)
* Check [docs/decisions.md](docs/decisions.md) before proposing architectural changes or new libraries so we never accidentally contradict prior choices.
* Record new or superseded decisions concisely in `docs/decisions.md` (direct, high-signal entries—never verbose prose).

## 5. Commercial & Play Store Licensing
* This app may be published and sold on the Google Play Store. **No proprietary/paid, non-commercial (`CC-BY-NC`), viral copyleft (`GPL`/`AGPL`), or unlicensed models, libraries, fonts, or assets.**
* Allow only permissive commercial-friendly licenses (`Apache 2.0`, `MIT`, `BSD`) or verified Play Store-safe Google SDKs, and track required attributions for an in-app Open Source Licenses screen.

## 6. Engineering, Documentation & Testing Standards
* Follow recommended Android/Kotlin practices: Jetpack Compose, unidirectional data flow (MVVM/UDF), offline-first resilience, clean module boundaries, and zero main-thread blocking.
* Keep documentation concise and accurate: KDoc on public interfaces/domain APIs, "why" comments on non-obvious logic, and up-to-date README/module notes.
* **Scenario-complete testing:** Every feature must include automated tests covering happy paths, edge cases, and failure/offline/corrupted-input states before completion.
