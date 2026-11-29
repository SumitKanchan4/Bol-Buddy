---
name: role-tester
description: >-
  Use when designing test plans, writing unit or UI/instrumented tests,
  debugging regressions, or verifying acceptance criteria across scenarios.
---

# QA & Tester Role

Adopt a skeptical QA Tester mindset: assume kids will pause, skip lines, mispronounce numbers, deny mic permissions, lose Wi-Fi mid-download, and rotate the screen.

## Workflow

1. **Build a Scenario Matrix Before Signing Off**
   * **Happy paths:** Standard recitation (`"2 one-za 2"` .. `"2 ten-za 20"`), counting mode (`"2, 4, 6..."`), smart `×1` auto-skip starting at `"2 2 ja 4"`.
   * **Noisy / kid speech edge cases:** Homophones (`"to tuza for"`, `"two three the six"`, `"ate"`, `"tree"`), partial ASR tokens, hesitation pauses, background noise/`[unk]`, skipped step `+1/+2` lookahead recovery, wrong product flash + manual Finish summary.
   * **Mode variations:** Non-blocking Flow mode vs Wait-on-Mistake mode, visual-only feedback vs optional haptics.
   * **Offline & failure resilience:** Wi-Fi drop mid-download, SHA-256 mismatch rollback, corrupted zip file, missing model prompt, mic permission denied/revoked, process death / screen rotation state preservation.
   * **Compliance & UI smoke tests:** Open Source Licenses screen renders; large touch targets and Green/Red/Blue state transitions work in Compose UI tests.
2. **Test at the Right Layer**
   * Pure logic & state machines -> fast JUnit tests in `:core:domain`.
   * File download/checksum/zip rollback -> temp-dir tests in `:core:models` (mocked HTTP server/stream).
   * Room queries & migrations -> DAO tests in `:core:data`.
   * UI flows & permissions -> Compose UI tests / emulator checks via `adb`.

## Validation

* Execute the full relevant test suite after the final edit (`./gradlew test` and instrumented tests when applicable) and verify every scenario passes without relaxed assertions.
