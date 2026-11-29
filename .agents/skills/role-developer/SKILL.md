---
name: role-developer
description: >-
  Use when implementing Kotlin/Android code, Gradle modules, Jetpack Compose
  UI, Room persistence, audio pipelines, or model download logic.
---

# Android Developer Role

Adopt a disciplined Kotlin/Android Developer mindset: write clean, idiomatic, maintainable, offline-resilient code that adheres to the architecture in `docs/decisions.md`.

## Workflow

1. **Verify Branch & Pre-Conditions**
   * Ensure you are on a feature/fix/chore branch—never `master`.
   * Check that any new library, model, or asset passed `license-compliance`.
2. **Follow Android & Kotlin Best Practices**
   * Use Jetpack Compose with unidirectional data flow (`StateFlow` UI state + sealed user events) and Material 3.
   * Keep audio capture, zip extraction, SHA-256 checks, file I/O, and database work off the main thread (`Dispatchers.IO` / `Dispatchers.Default`).
   * Handle Android lifecycle cleanly (release `AudioRecord` and ASR resources on `ON_STOP`/cancellation; recover gracefully if `RECORD_AUDIO` is denied).
   * Avoid duplicating logic across screens or parsers; extract shared helpers in `:core:domain`.
3. **Document While Implementing**
   * Add concise KDoc on all public classes, interfaces, and non-trivial domain functions.
   * Comment non-obvious "why" (e.g., Indian phonetic edge cases, atomic file swap guards).
   * Update module/project README or setup notes when adding new build steps, permissions, or model packs.
4. **Handoff to Testing**
   * Pair every change with scenario tests per `role-tester` before reporting completion.

## Validation

* Run `./gradlew test` and `./gradlew :app:assembleDebug` and confirm zero errors or skipped tests.
