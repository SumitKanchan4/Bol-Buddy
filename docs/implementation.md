# BolBuddy Android Implementation Specification

Technical execution spec aligned with [reefined-idea.md](reefined-idea.md), [decisions.md](decisions.md), and [GEMINI.md](../GEMINI.md).

---

## 1. Project & Build Targets

* **Application ID:** `com.bolbuddy` *(pending final confirmation before Phase 0 scaffold)*
* **Language / UI:** Kotlin + Jetpack Compose (Material 3) + Coroutines / `StateFlow` (MVVM/UDF)
* **Android SDK:** `minSdk = 26` · `compileSdk = 35` · `targetSdk = 35`
* **JDK / Gradle:** OpenJDK 21 · Gradle `8.11.1` wrapper · Version Catalog (`gradle/libs.versions.toml`)
* **ABIs:** `arm64-v8a` (physical phones) and `x86_64` (AVD emulator verification)
* **License Rule:** Strictly `Apache 2.0`, `MIT`, `BSD`, or Play Store-safe Google SDKs; zero ads, zero telemetry, and an in-app **Open Source Licenses** screen (`NOTICE` compliance).

---

## 2. Multi-Module Architecture

```text
BolBuddy/
├── app/                   # Compose screens, Navigation, ViewModels, AppContainer, Share intents
├── core/
│   ├── domain/            # Pure Kotlin/JVM: IndianCadenceNormalizer, TableSessionEngine, PoemMatcher, domain models
│   ├── speech/            # AsrEngine, AudioCapturePipeline, SherpaParakeetAsrEngine (Parakeet 110M + Silero VAD), TtsEngine interface
│   ├── models/            # GitHub Releases manifest client, HTTP downloader, SHA-256 verifier, atomic zip extractor
│   └── data/              # Room DB (profiles, subjects, topics, sessions, mistakes, poems) & DataStore settings
├── models/
│   └── manifest.json      # Versioned catalog of downloadable model packs on SumitKanchan4/Bol-Buddy Releases
└── docs/
    ├── idea.md
    ├── reefined-idea.md
    ├── decisions.md
    ├── implementation.md
    └── tasks.md
```

---

## 3. Core Module Contracts

### A. `:core:domain` (Pure Kotlin/JVM — No Android Imports)
* **`IndianCadenceNormalizer`:**
  * Converts noisy ASR transcripts into normalized numbers and step candidates.
  * Handles Indian table phrasing (`"2 2 ja 4"`, `"to tuza for"`, `"two twos are four"`, `"two into two four"`), plain counting (`"2, 4, 6..."`), and compound numbers (`1`–`400`, e.g., `"one hundred twenty"` / `"one twenty"` → `120`).
* **`TableSessionEngine`:**
  * Generates 10 steps (`N × 1..10`) for tables `2..20`.
  * **Smart `×1` Auto-Skip:** At step `0`, if the child begins directly at `N × 2 = 2N` (`"2 2 ja 4"`), skips `×1` cleanly without flashing Red.
  * **Non-Blocking Flow (Default):** Advances on match (`GREEN`); logs wrong answers (`RED` flash without stalling rhythm); detects `+1`/`+2` skipped steps (`MISSED` logged, flashes `RED`, jumps to current step and restores `GREEN`).
  * **Wait-on-Mistake Mode (Toggle):** Stays on the current flashcard in `RED` until corrected.
  * **Manual Finish & Stars:** Computes `redCount`, `List<MistakeItem(expected, heard, type)>`, and star score (`3★` for 0 reds, `2★` for 1–2 reds, `1★` for completion).

### B. `:core:models` (GitHub Releases Model Pack Manager)
* **Manifest Schema (`models/manifest.json`):**
  * Entries keyed by `packId` (e.g., `asr-parakeet-110m-en-v1`) with `version`, `language`, `downloadUrl`, `sha256`, `sizeBytes`, `license`, and `noticeText`.
* **Safe Download & Unpack Pipeline:**
  * Streams download on `Dispatchers.IO` emitting `DownloadState` (`Idle`, `Downloading(progress)`, `Verifying`, `Extracting`, `Ready`, `Error`).
  * Verifies SHA-256 before extraction; unpacks into a staging directory and atomically renames into `filesDir/models/<packId>/`, cleaning temp files on any failure or cancellation.

### C. `:core:speech` (Offline Streaming Audio & ASR/TTS Interfaces)
* **`AsrEngine`:** `startListening(config)`, `stopListening()`, `events: Flow<AsrEvent>` (`Ready`, `PartialText`, `FinalText`, `Amplitude`, `Error`, `Stopped`).
* **`AudioCapturePipeline`:** Captures 16 kHz mono 16-bit PCM (`512`-sample frames, `MIC` primary source) via `AudioRecord` on a dedicated audio-priority loop; manages `AcousticEchoCanceler` if optional sound cues are enabled; releases native handles cleanly on lifecycle stop.
* **`SherpaParakeetAsrEngine` (Phase 1):** Uses `com.k2fsa.sherpa.onnx:sherpa-onnx:2.0.3` (`Apache 2.0`, auto-resolved to `:core:speech/local-maven`) + NVIDIA & Suno `Parakeet TDT-CTC 110M INT8` (`CC-BY-4.0`) + `Silero VAD` (`MIT`) from `models-v3`. Decouples capture from inference via a growing utterance window (`<= 12 s`), noise-gated AGC normalization, ~448 ms streaming partials, and singleton `SherpaModelCache`.
* **`TtsEngine`:** Interface defined in `:core:speech` (stubbed in Phase 1; backed by Android offline `TextToSpeech` in Phase 3).

### D. `:core:data` (Room + DataStore)
* **Room Entities (Designed Upfront for Syllabus Expansion):**
  * `KidProfileEntity(id, name, isDefault, createdAtEpochMs, activeClass)`
  * `SubjectEntity(id, profileId, name)`
  * `BookEntity(id, subjectId, title)`, `TopicEntity(id, bookId, title)` (a chapter, read through the view `Chapter`)
  * `PracticeSessionEntity(id, profileId, mode, targetLabel, redCount, starsEarned, completedAt)`
  * `MistakeRecordEntity(id, sessionId, expectedText, heardText, mistakeType)`
  * *(Phase 2)* `PoemItemEntity` · *(Phase 3)* `QaItemEntity`
* **DataStore:** Stores user preferences (`waitOnMistakeDefault`, `hapticsEnabled`, `soundCuesEnabled`, `debugTranscriptEnabled`, installed model versions).

### E. `:app` (Jetpack Compose UI — Phase 1)
* **`ModelSetupScreen`:** First-launch download card for `Parakeet TDT-CTC 110M + Silero VAD` (~96.8 MiB from GitHub Releases `models-v3`) with progress bar, retry, and offline-ready indicator.
* **`HomeScreen`:** Editable kid profile header, table selector (`2`–`20`), Flow vs Wait-on-Mistake toggle, optional haptics/debug transcript toggles, stars/streak badge, and Open Source Licenses button.
* **`TablePracticeScreen`:** Full-screen color-reactive surface (`Neutral Blue` / `Green` / `Red` flash), large `N × k = ?` card, 10 step dots, subtle mic pulse, optional raw transcript debug strip, and prominent **Finish** button.
* **`ResultPage`:** What went well and what to say again, with stars and **Practise these** (Phase 1 had a separate summary screen; see [ADR-021](decisions.md)).
* **`LicensesScreen`:** Displays `Apache 2.0` / `MIT` / `BSD` / `CC-BY-4.0` library & model attributions (`Sherpa-ONNX 2.0.3`, `NVIDIA / Suno Parakeet TDT-CTC 110M`, `Silero VAD`, `ONNX Runtime`, AndroidX/Compose, Kotlin).

---

## 4. Phase 2 & Phase 3 Extension Points

* **Phase 2 (Active on `feat/phase2-poems`):** `ACTION_SEND` (`image/*`, `text/plain`), CameraX capture + Compose drag cropper, Clipboard paste, bundled Google ML Kit Text Recognition v2 (Latin + Devanagari offline), Review/Edit/Save UI (screens replaced by [ADR-028](decisions.md); into `Profile → Subject → Topic → PoemItemEntity`, Room `v1 -> v2`), on-demand `AI4Bharat IndicConformer` Hindi INT8 pack (`models-v4`), `PoemMatcher` (streaming partials + Devanagari normalization + skip lookahead), `Read` vs `Blur` + `Hold-to-Peek` recitation (`PoemPracticeScreen`), and `PoemSummaryScreen`.
* **Phase 3 (`feat/phase3-tts-qa`):** `AndroidOfflineTtsEngine` (`en-IN` / `hi-IN`) for spoken mistake feedback, multi-Q&A extraction & confirmation editor, TTS oral quiz flow, and downloadable compact `Apache 2.0`/`MIT` semantic/SLM packs (`all-MiniLM-L6-v2` INT8 ~23 MB or `SmolLM2` `Apache 2.0`).

---

## 5. Quality & Verification Gates

* **Pure Domain Unit Tests (`:core:domain`):** Happy paths, 30+ Indian English phonetic variants, `×1` auto-skip, wrong answer logging, `+1/+2` skip lookahead, Wait-on-Mistake blocking, manual Finish & stars, noise/`[unk]` rejection.
* **Downloader & Data Tests (`:core:models`, `:core:data`):** Mock HTTP download + SHA-256 mismatch cleanup + corrupted zip rollback; Room DAO CRUD & cascade queries.
* **UI & Device Checks (`:app`):** Compose UI state/permission tests, `./gradlew test`, `./gradlew :app:assembleDebug`, AVD `koshvault_test` smoke run via `adb`, and physical device Airplane-Mode calibration with child speech.
