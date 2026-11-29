# BolBuddy Architecture & Product Decisions

Concise log of active decisions so future changes stay aligned. Supersede rather than silently override.

| ID | Topic | Choice | Status |
| :--- | :--- | :--- | :--- |
| ADR-001 | Live Recitation Flow | Non-blocking flow + optional Wait-on-Mistake + manual Finish summary | Active |
| ADR-002 | Offline Speech Engine | Embedded streaming ASR (`Vosk` behind `AsrEngine`), not native `SpeechRecognizer` | Active |
| ADR-003 | Voice TTS & Verba-TTS | Pluggable `TtsEngine` (Android offline TTS now; `Verba-TTS` blocked/spike) | Active |
| ADR-004 | Live Feedback Modality | Visual-only Red/Green glow during mic streaming (optional haptics / AEC sound) | Active |
| ADR-005 | Maths Tables Scope | Tables 2–20 (`×1..×10`, auto-skip `×1`), Indian English only (no Hindi tables) | Active |
| ADR-006 | Feature Phasing | P1 Tables → P2 Poems (Image+Text, En+Hi) → P3 TTS Feedback & Q&A | Active |
| ADR-007 | Syllabus Data Model | Optional kid profiles scaling to `Profile → Subject → Topic → Content` | Active |
| ADR-008 | Model Distribution | Light base APK (~20–30 MB); models downloaded from GitHub Releases + SHA-256 | Active |
| ADR-009 | Licensing & Git Flow | Commercial-safe `Apache 2.0`/`MIT`/`BSD` only; squash-merge branches to `master` | Active |

---

### ADR-001: Non-Blocking Flow with Optional Wait-on-Mistake
* **Decision:** Keep recitation non-blocking by default (Green on track, Red flash on mistake/skip while continuing, manual **Finish** showing red count & missed items), plus an optional "Wait on Mistake" beginner toggle and lightweight Stars/Streaks.
* **Reason:** Blocking on one missed step breaks a child's fast table/poem rhythm and desynchronizes live ASR.

### ADR-002: Embedded Offline Streaming ASR (`AsrEngine`)
* **Decision:** Abstract ASR behind `:core:speech`'s `AsrEngine` and start Phase 1 with `vosk-android` (`vosk-model-small-en-in-0.4`, ~36 MB) rather than Android's native `SpeechRecognizer`; allow swapping in Sherpa-ONNX later.
* **Reason:** Native `SpeechRecognizer` ignores silence-timeout extras (~3–5s cutoffs), plays system restart beeps, requires manual Google offline pack downloads, and performs poorly on children's voices.

### ADR-003: Pluggable `TtsEngine` & Verba-TTS-Indic-Zero Status
* **Decision:** Defer `Verba-TTS-Indic-Zero` to a spike only if permissive weights are published; use Android offline `TextToSpeech` (`en-IN`/`hi-IN`) behind `TtsEngine` in Phase 3 (with Sherpa-ONNX Piper/VITS as optional offline pack).
* **Reason:** `Verba-TTS-Indic-Zero` (`suryatk.in`) currently has no public weights, Android SDK, or license, and its author notes robotic output.

### ADR-004: Visual-First Live Feedback
* **Decision:** Use visual-only Red/Green screen transitions while the mic is active, with optional haptics and AEC-guarded chimes/buzzes.
* **Reason:** Speaker chimes/buzzes bleed back into continuous offline ASR and trigger false speech detections.

### ADR-005: Maths Tables Rules (Indian English Only)
* **Decision:** Support tables 2–20 (`×1..×10`, 10 steps), auto-skipping `×1` without red if the child starts at `×2` (`"2 2 ja 4"`). Exclude Hindi tables for now.
* **Reason:** Matches common Indian school cadence while avoiding unneeded Phase 1 scope.

### ADR-006: Feature Phasing & Future Compact Q&A
* **Decision:** Phase 1 = English Maths Tables; Phase 2 = English + Hindi Poems (Camera/Crop + WhatsApp Image/Text Share + Clipboard + ML Kit OCR + Review/Save); Phase 3 = TTS mistake review + multi-Q&A quiz via compact models (tens to ~300 MB ONNX/LiteRT).
* **Reason:** Ships table practice fast while keeping Q&A semantic grading cleanly decoupled.

### ADR-007: Profile → Subject → Topic Syllabus Schema
* **Decision:** Design Room tables upfront around optional kid profiles (`Profile → Subject → Topic → Content`), starting simply with profile + saved poems.
* **Reason:** Supports building a full offline school syllabus over time without destructive DB migrations.

### ADR-008: Light Base APK + GitHub Releases Model Packs
* **Decision:** Keep the APK lean (~20–30 MB) and download ASR/TTS/Q&A model packs once over Wi-Fi from `SumitKanchan4/Bol-Buddy` GitHub Releases with SHA-256 verification and atomic extraction. (ML Kit OCR uses bundled or Play Services delivery.)
* **Reason:** Zero server cost, slim initial install, and 100% offline runtime once cached.

### ADR-009: Commercial-Safe Licensing & `master` Squash Workflow
* **Decision:** Allow only permissive commercial-friendly licenses (`Apache 2.0`, `MIT`, `BSD`, Play Store-safe Google SDKs) with an in-app Open Source Licenses screen; develop only on feature branches and squash-merge to `master` after user confirmation.
* **Reason:** Preserves clean Git history and legal readiness for a paid Google Play Store kids' app.
