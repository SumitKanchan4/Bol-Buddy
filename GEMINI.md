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
* **One branch at a time.** Finish, squash-merge and delete the current branch before starting the next one.

## 4. Decision Continuity (`docs/decisions.md`)
* Check [docs/decisions.md](docs/decisions.md) before proposing architectural changes or new libraries so we never accidentally contradict prior choices.
* Record new or superseded decisions concisely in `docs/decisions.md` (direct, high-signal entries—never verbose prose).

## 5. Commercial & Play Store Licensing
* This app may be published and sold on the Google Play Store. **No proprietary/paid, non-commercial (`CC-BY-NC`), viral copyleft (`GPL`/`AGPL`), or unlicensed models, libraries, fonts, or assets.**
* Allow only permissive commercial-friendly licenses (`Apache 2.0`, `MIT`, `BSD`), the `SIL Open Font License 1.1` for fonts only, or verified Play Store-safe Google SDKs, and track required attributions for an in-app Open Source Licenses screen.

## 6. Engineering, Documentation & Testing Standards
* Follow recommended Android/Kotlin practices: Jetpack Compose, unidirectional data flow (MVVM/UDF), offline-first resilience, clean module boundaries, and zero main-thread blocking.
* Keep documentation concise and accurate: KDoc on public interfaces/domain APIs, "why" comments on non-obvious logic, and up-to-date README/module notes.
* **Scenario-complete testing:** Every feature must include automated tests covering happy paths, edge cases, and failure/offline/corrupted-input states before completion.

## 7. Reuse, No Duplication
* Search the codebase before writing a function, component, query or parser. Extend what exists; never write a second version of it.
* Logic used by two screens lives once: rules and matching in `:core:domain`, queries in `:core:data`, shared UI in `app/.../ui/components`.
* When a screen is replaced, delete the old one in the same branch. No dead or commented-out code.

## 8. No Hard-Coding
* Text the user can see or hear goes in `strings.xml`, so Hindi screens need no code change.
* Colours, fonts, shapes and sizes come from the theme. Limits, thresholds, timings, class names, URLs and database keys are named constants, defined once beside the code that owns them.
* No keys, passwords, personal names or real children's data in the repository, tests or sample data.

## 9. Database: One Fact, One Place
* Store a fact once and reach it through its parent (Kid -> Class -> Subject -> Book -> Chapter -> Item). Calculate totals, percentages, stars and streaks from the saved attempts.
* Keep a second copy only for a measured speed need or for history that must not change later. Write the reason in the entity's KDoc.
* Every schema change ships with a migration and a migration test. Never use a destructive migration: a child's work must never be lost.

## 10. Performance and Accuracy Come First
* When goals compete, accurate marking and a fast app win over looks and extra features.
* Nothing slow on the main thread. Load only what a screen shows: filter, count and limit in SQL, not in memory.
* Any change to speech, matching, scanning or OCR is measured before and after on the same saved samples. It is not merged if accuracy or speed drops.
* If the app is unsure what it heard, it asks again. It never marks a child wrong on a guess.
* The app must work on every phone Google Play offers it to. Never tune or fix for one model or brand: ask the phone what it can do, and keep a fallback for when it can't.
* Test on a low-cost phone as well as the Pixel 7a before a release.

## 11. Google Play: Always Ready to Publish
* Check the current rules on Google's own pages before each release, and whenever a permission, SDK, model or the target Android version changes. Do not rely on memory.
* Always meet: the current target API level, 16 KB page support in every native library, the Families policy, and a Data safety form that matches what the app really does.
* Ask for a permission only when the child uses that feature, and keep the app usable if it is refused.

## 12. Children's Privacy and Safety
* Voice recordings, photos and answers stay on the phone. Audio is never saved. No ads, analytics, tracking or accounts.
* The one exception is the parent's own Google backup: off until the parent turns it on behind the parent check, and sent only when the phone encrypts it (ADR-036). It holds only content, progress and settings, never voice packs or anything the app can download again (ADR-018).
* Deleting a kid, a book or a scan needs a clear confirmation. Links out of the app and settings sit behind the parent check.

## 13. Usable by Every Child
* Build screens from the agreed prototype (`docs/decisions.md`, ADR-017). A change to the look is agreed there first.
* Touch targets at least 48 dp, text contrast at least 4.5:1, right and wrong shown by icon and words as well as colour. Works with TalkBack, large text and reduced motion.
* Every screen can be read aloud, in simple words. Errors say what to do next.

## 14. Done Means Checked
* A feature is done when its tests pass, it has been seen working on a device, old code is removed and the docs match.
* Report results as they are. Say what was not tested.
