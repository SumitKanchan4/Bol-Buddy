# BolBuddy Architecture & Product Decisions

Concise log of active decisions so future changes stay aligned. Supersede rather than silently override.

| ID | Topic | Choice | Status |
| :--- | :--- | :--- | :--- |
| ADR-001 | Live Recitation Flow | Non-blocking flow + optional Wait-on-Mistake + manual Finish summary | Active |
| ADR-002 | Offline Speech Engine | Replaced native `SpeechRecognizer` with embedded `AsrEngine` (Vosk initially; superseded by `ADR-010`) | Superseded |
| ADR-003 | Voice TTS & Verba-TTS | Pluggable `TtsEngine` (Android neural offline TTS first; default voice superseded by `ADR-016`) | Active |
| ADR-004 | Live Feedback Modality | Visual-only Red/Green glow during mic streaming (optional haptics / AEC sound) | Active |
| ADR-005 | Maths Tables Scope | Tables 2–20 (`×1..×10`, auto-skip `×1`), Indian English only (no Hindi tables) | Active |
| ADR-006 | Feature Phasing | P1 Tables → P2 Poems → P3 TTS Prompts & Random Tables / Q&A / Blanks / Meanings → P4 UX Rebuild, Progress & Spoken Mistakes | Active |
| ADR-007 | Syllabus Data Model | Optional kid profiles scaling to `Profile → Subject → Topic → Content` | Active |
| ADR-008 | Model Distribution | Light base APK (~20–30 MB); models downloaded from GitHub Releases + SHA-256 | Active |
| ADR-009 | Licensing & Git Flow | Commercial-safe `Apache 2.0`/`MIT`/`BSD` only; squash-merge branches to `master` | Active |
| ADR-010 | Sherpa-ONNX Whisper Base | Replaced Vosk with `Sherpa-ONNX` + `Silero VAD` + `Whisper Base` INT8 (superseded by `ADR-011`) | Superseded |
| ADR-011 | Parakeet TDT-CTC 110M | `Sherpa-ONNX` (`Apache 2.0`) + `Silero VAD` (`MIT`) + `Parakeet TDT-CTC 110M` INT8 (`CC-BY-4.0`) | Active |
| ADR-012 | Hindi IndicConformer + ML Kit OCR | On-demand `AI4Bharat IndicConformer` Hindi INT8 (`models-v4`) + bundled ML Kit v2 (`Latin` + `Devanagari`) + multi-page CameraX/Crop/line-select scanner | Active |
| ADR-013 | Noisy-Room Front-End Filtering | `95 Hz` HPF + percentile `AdaptiveVadGate` + windowed AGC + 6s overlap + optional hardware `Noisy Room Filter` toggle | Active |
| ADR-014 | Phase 3 Quiz & Grading Model | Hands-free TTS→ASR turn-taking, 3-tier word-by-word `%` colors (`>=80%` Green, `50–79%` Amber, `<50%` Red), Subject language default + per-item override | Active |
| ADR-015 | Phase 4 Student-First UX, Class Scoping & Trend Reports | 4 tabs (`Home`, `Subjects`, `Reports`, `Settings`), dedicated `Tables` screen (`2–5`..`16–20` bands), privacy-safe Kid Profiles (`Avatar Style`, `Active/Highest Class`, no `Sex`), `MIGRATION_3_4`, spoken mistake review, Voice Dictate & `Parent Lock` | Active |
| ADR-016 | App Voice | `Kokoro-82M` (`Apache 2.0`) voice `hf_alpha` from DeskBuddy as an optional download behind `TtsEngine`; Android TTS stays as fallback | Accepted, not built |
| ADR-017 | Notebook UI | Build every screen from the agreed notebook-and-parrot prototype; fonts `Baloo 2`, `Mukta`, `Kalam` (`SIL OFL 1.1`, user-approved) | Active |

---

### ADR-001: Non-Blocking Flow with Optional Wait-on-Mistake
* **Decision:** Keep recitation non-blocking by default (Green on track, Red flash on mistake/skip while continuing, manual **Finish** showing red count & missed items), plus an optional "Wait on Mistake" beginner toggle and lightweight Stars/Streaks.
* **Reason:** Blocking on one missed step breaks a child's fast table/poem rhythm and desynchronizes live ASR.

### ADR-002: Embedded Offline Streaming ASR (`AsrEngine`) — Superseded by ADR-010
* **Decision:** Abstract ASR behind `:core:speech`'s `AsrEngine` (initially tried `vosk-android` with `vosk-model-small-en-in-0.4`, now replaced by `ADR-010`).
* **Reason:** Native `SpeechRecognizer` ignores silence-timeout extras (~3–5s cutoffs), plays system restart beeps, requires manual Google offline packs, and performs poorly on children's voices.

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
* **Decision:** Keep the APK lean and download ASR/TTS/Q&A model packs once over Wi-Fi from `SumitKanchan4/Bol-Buddy` GitHub Releases with SHA-256 verification and atomic extraction. (ML Kit OCR uses bundled or Play Services delivery.)
* **Reason:** Zero server cost, slim initial install, and 100% offline runtime once cached.

### ADR-009: Commercial-Safe Licensing & `master` Squash Workflow
* **Decision:** Allow only permissive commercial-friendly licenses (`Apache 2.0`, `MIT`, `BSD`, Play Store-safe Google SDKs) with an in-app Open Source Licenses screen; develop only on feature branches and squash-merge to `master` after user confirmation.
* **Reason:** Preserves clean Git history and legal readiness for a paid Google Play Store kids' app.

### ADR-010: Upgrade ASR from Vosk 0.4 to Sherpa-ONNX + Silero VAD + Whisper Base INT8 — Superseded by ADR-011
* **Decision:** Replaced `vosk-android` (`vosk-model-small-en-in-0.4`) with `Sherpa-ONNX` + `Whisper Base` INT8 (`models-v2`), now superseded by `ADR-011`.
* **Reason:** Pixel 7a live testing and recorded-clip benchmarking showed `Whisper Base` (`74M`) formatted spoken two-digit numbers awkwardly (`"12"` → `"1, 2"`, `"15"` → `"One, five"`, `"30"` → `"3, 0"`) and missed rapid `"2 one ja 2"` phrases.

### ADR-011: Parakeet TDT-CTC 110M INT8 (`CC-BY-4.0`) + Rolling Context & AGC (`models-v3`)
* **Decision:** Use NVIDIA & Suno `Parakeet TDT-CTC 110M INT8` (`CC-BY-4.0`, user-approved attribution in `LicensesScreen`) with `Silero VAD` (`MIT`), noise-gated AGC, and a growing context window (`<= 12 s`) via `Sherpa-ONNX` (`Apache 2.0`) for English ASR; Phase 2 Hindi will add a separate Hindi pack behind `AsrEngine`.
* **Reason:** On the user's real Pixel 7a Table 19 recording, `Parakeet TDT-CTC 110M` decoded ~21x faster than realtime (`1.47 s` for `30.8 s`) and outperformed `Whisper Base`, `Whisper Small`, `Moonshine Base`, `Zipformer+Hotwords`, and `Parakeet 0.6B Redux` on Indian cadence (`"eightza"`, `"tenza"`).

### ADR-012: Hindi `IndicConformer` INT8 (`models-v4`), Bundled ML Kit OCR & Multi-Page Crop/Select Scanner
* **Decision:** Keep English `Parakeet TDT-CTC 110M INT8` as default (`models-v3`), offer `AI4Bharat IndicConformer` Hindi INT8 (`MIT`, `models-v4`, ~173 MB zip) as an optional on-demand offline download inside `Sherpa-ONNX` `OfflineNemoEncDecCtcModelConfig`, and bundle ML Kit Text Recognition v2 (`text-recognition` + `text-recognition-devanagari` `16.0.1`), `CameraX 1.4.1` (`Apache 2.0`), and a pure Compose multi-page cropper + interactive line-selection overlay (`PoemScanViewModel`).
* **Reason:** Benchmarked `IndicConformer` Hindi INT8 decoded `9.2 s` Hindi TTS audio to 100% Devanagari in `0.59 s` while reusing `:core:speech`'s exact `SherpaModelCache` loader; bundled ML Kit works immediately in Airplane Mode with zero third-party cropper libraries, and multi-page scanning + synced image-box/checklist toggling lets users exclude textbook QR codes, headings, and margin noise across multi-page poems.

### ADR-013: Noisy-Room Front-End Conditioning & Optional Hardware Multi-Mic Filter
* **Decision:** Add a stateful `95 Hz` Butterworth high-pass filter, 20th-percentile `AdaptiveVadGate`, windowed clang-resistant `SpeechAgcNormalizer`, `6.0 s` overlap-preserving forced commits, and an optional Home **Noisy Room Filter** toggle (`AudioSource.VOICE_COMMUNICATION` + Android `NoiseSuppressor`), instead of bundling `GTCRN` (`523 KB`) or `DPDFNet2` (`10.2 MB`).
* **Reason:** Benchmarks against real soft child Table 19 audio (`p50 = 0.0080` RMS) showed both `GTCRN` and unblended `DPDFNet2` attenuated soft child consonants (`38`, `76`, `114`) while adding `2.8×–6.6×` CPU overhead; DSP conditioning + optional hardware multi-mic beamforming eliminates VAD noise-latching and transient gain suppression at ~0% CPU cost.

### ADR-014: Phase 3 Oral Quiz Turn-Taking, Word-by-Word Grading & Subject Language Default
* **Decision:** Build Phase 3 as Slice 3A (`AndroidOfflineTtsEngine` neural local voices + Random Table Quiz `2–20` + `Retry Missed Only`) and Slice 3B (`Profile → Subject → Chapter → Type` for EN/HI Q&A, Blanks, Word Meanings + `MIGRATION_2_3` session accuracy fields), using deterministic word-by-word matching with 3-tier live `%` colors (`>= 80%` Green, `50–79%` Amber, `< 50%` Red; strict `100%` pass for Tables/Blanks/Meanings, `>= 80%` for Q&A). Subjects set default `en`/`hi` language with per-item override; Finish-screen spoken mistake feedback & Progress Reports move to Phase 4.
* **Reason:** Trains kids toward exact textbook recall without heavy SLM/embedding packs or `GPL`/`CC-BY-NC` TTS license conflicts (`espeak-ng`/`Piper`), avoids mid-item ASR language swaps, and preps Room metrics cleanly for Daily/7-day/Subject/Chapter reports.

### ADR-015: Phase 4 4-Tab UX, Privacy-Safe Profiles, Universal Tables & Time-Trend Reports
* **Decision:** Reorganize top-level navigation to `Home`, `Subjects`, `Reports`, and `Settings` (with Name+Avatar dropdown header, optional `Parent Lock` math check, and no `Sex` field). Scope subjects/chapters per active Class while keeping Multiplication Tables universal across all classes on a dedicated `Tables` screen (`2–5`..`16–20` bands + stepper), merge Poems + Study Q&A/Blanks/Meanings inside Chapters with offline Voice Dictate, compute `7D`/`30D`/`All` improved-vs-declined deltas in pure Kotlin, and read Finish-screen mistakes aloud via `TtsEngine`.
* **Reason:** Matches kid/parent usability without redundant `(EN)`/`(HI)` clutter, complies strictly with Play Store Families privacy rules, avoids external chart/TTS license risks, and preserves Slice 2/3 data safely across Room `MIGRATION_3_4`.

### ADR-016: Kokoro Voice from DeskBuddy
* **Decision:** Add a `TtsEngine` that speaks with `Kokoro-82M` voice `hf_alpha` (Hindi and Indian-accent English), reusing DeskBuddy's `KokoroVoice`, `Phonemes.kt` and `Hindi.kt`. It is an optional Wi-Fi download (~360 MB full size; the ~132 MB INT8 pack is to be compared on a phone first). `AndroidOfflineTtsEngine` stays as the fallback.
* **Reason:** `Kokoro` is `Apache 2.0`, and DeskBuddy's own pronunciation rules avoid the `GPL` `espeak-ng`. Checked Dec 2026: `Supertonic 3` speaks Hindi but is `OpenRAIL` (use restrictions), and `Phonon` Hindi is `CC BY-NC` (no paid apps). The current `Sherpa-ONNX 2.0.3` already includes the Kokoro classes, so no library upgrade is expected.
* **Check while building:** Kokoro mumbles very short text, so single dictation words need a carrier sentence or a repeat; DeskBuddy needs Android 13 while BolBuddy supports Android 8, so `AudioTrack.setStartThresholdInFrames` (API 31) needs a guard; speed and memory on low-cost phones are untested.

### ADR-017: Notebook UI from the Agreed Prototype
* **Decision:** Replace the Phase 4 look screen by screen with the clickable prototype (https://claude.ai/artifact/9vYUP6uXN8XidZFEVZdGGR): subjects as covered notebooks, Tables as a slate, and Mithu the parrot who listens and speaks. Tabs become `Home`, `Books`, `Plan`, `Reports`; `Settings` keeps its tab until `Plan` is built. Past classes are an archive behind a dropdown. Dictation is spoken by the app and spelled by the child. The Phase 4 screens stay in use until their replacement is ready.
* **Fonts:** `Baloo 2` (headings), `Mukta` (text), `Kalam` (handwriting, added with dictation) under `SIL OFL 1.1`, which allows use inside a paid app.
* **Reason:** The user approved this design and did not like the earlier look. One screen group per branch keeps the app working throughout.

### ADR-018: Backup Is the Parent's Choice and Holds Only the Child's Work
* **Decision:** Use Android's own Google backup, off until the parent turns it on in `Settings` (the parent check always asks, even with `Parent Lock` off). `StudyBackupAgent` reads that switch; `res/xml/backup_rules.xml` and `data_extraction_rules.xml` limit the copy to the database and the settings. Turning it off replaces the cloud copy with an empty file at the next backup. A direct phone-to-phone copy always works, because it never reaches the cloud.
* **Reason:** A lost or broken phone must not lose a child's work. Before this, backup was on but never worked: the voice packs went over Android's 25 MB limit, so Android skipped all of it (`Size quota exceeded`, seen on the emulator). Voice packs are downloaded again at start.
* **Limits:** Android decides when to back up (about once a day, idle, on Wi-Fi) and only if backup is on in the phone's own settings, which an app cannot read. A new database file must be added to both lists.
