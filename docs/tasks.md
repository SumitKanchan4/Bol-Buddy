# BolBuddy Delivery Tasks

Task tracker following [implementation.md](implementation.md), [decisions.md](decisions.md), and role checklists in [.agents/skills/](../.agents/skills/).

---

## Phase 0: Repository Bootstrap & Model Hosting (`chore/repo-init`)
* [x] Confirm `com.bolbuddy` application ID and begin on `chore/repo-init` (with clean `master` root, never commit directly on `master`)
* [x] Initialize Git, add Android `.gitignore`, configure remote `origin` → `https://github.com/SumitKanchan4/Bol-Buddy.git`
* [x] Scaffold Gradle multi-module project (`gradle/libs.versions.toml`, `:app`, `:core:domain`, `:core:models`, `:core:speech`, `:core:data`), Gradle `8.11.1` wrapper, `local.properties`, and root `README.md`
* [x] Verify `license-compliance` for all Phase 0/1 dependencies (`vosk-android`, `jna` via Apache 2.0, Compose, Room, DataStore)
* [x] Publish `vosk-model-small-en-in-0.4.zip` (`Apache 2.0`) + `models/manifest.json` under `models-v1` GitHub Release
* [x] Run `./gradlew test` & `./gradlew :app:assembleDebug` and confirm before squash-merging `chore/repo-init` into `master`

---

## Phase 1A: Core Domain, Downloader & Persistence (`feat/phase1-core`)
* [x] **`:core:domain` (`role-developer`):** Implement `IndianCadenceNormalizer` (Indian table cadence, counting, compound numbers, phonetic homophones) + KDoc
* [x] **`:core:domain` (`role-developer`):** Implement `TableSessionEngine` (`2–20`, `×1..×10`, `×1` auto-skip, non-blocking flow, `+1/+2` lookahead, Wait-on-Mistake toggle, Finish summary & stars) + KDoc
* [x] **`:core:domain` (`role-tester`):** Write comprehensive unit tests covering 30+ noisy ASR variants, edge cases, skips, blocking/non-blocking modes, and Finish summaries
* [x] **`:core:models` (`role-developer` + `role-tester`):** Implement `GitHubModelRepository` (manifest parser, streaming progress, SHA-256 check, atomic zip unpack, rollback) + failure/corruption unit tests
* [x] **`:core:data` (`role-developer` + `role-tester`):** Implement Room database (`KidProfile`, `Subject`, `Topic`, `PracticeSession`, `MistakeRecord`), DataStore preferences, and DAO tests

---

## Phase 1B: Offline Speech Pipeline & Compose UI (`feat/phase1-tables-ui`)
* [x] **`:core:speech` (`role-developer`):** Implement `AsrEngine`, `AudioCapturePipeline` (16 kHz `512`-sample PCM + lifecycle/AEC), `SherpaParakeetAsrEngine` (`Sherpa-ONNX 2.0.3` + `Parakeet TDT-CTC 110M` INT8 + `Silero VAD` + rolling-context AGC), `SpeechSignalProcessing`, and `TtsEngine` stub
* [x] **`:core:speech` (`role-tester`):** Benchmark 7 offline Sherpa-ONNX models against real Pixel 7a table recitation (`29_Nov_at_1_51_pm.wav`), add unit tests for `SpeechAgcNormalizer`, `TranscriptCleaner`, `PcmFloatConverter`, and `SherpaParakeetPaths`, and publish `models-v3` release
* [x] **`:app` (`role-developer`):** Implement `ModelSetupScreen`, `HomeScreen`, `TablePracticeScreen` (Blue/Green/Red visual states + optional debug transcript), `SessionSummaryScreen`, and `LicensesScreen` (with `CC-BY-4.0` NVIDIA/Suno Parakeet attribution)
* [x] **`:app` (`role-tester`):** Add Compose UI tests (permission denial/recovery, color state transitions, summary breakdown, Licenses screen)
* [x] **Verification & Merge (`git-squash-workflow`):** Run full `./gradlew test`, `./gradlew :app:assembleDebug`, AVD `koshvault_test` UI tests, physical Pixel 7a live recitation verification (parent & child), confirm with user, and squash-merge to `master`

---

## Phase 2: Poem & Text Recitation — English & Hindi (`feat/phase2-poems`)
* [x] Verify licenses for ML Kit Text Recognition v2 (Latin + Devanagari) (`Apache 2.0` / Play Store-safe SDK) and evaluate Hindi (`hi`) ASR pack (`AI4Bharat IndicConformer` `MIT`, published in `models-v4`) for Devanagari poems
* [x] Add multi-pack language routing in `AsrEngine` / `VoicePackManager` (keeping `Parakeet 110M` for English and on-demand `IndicConformer` for Hindi poems)
* [x] Implement `ACTION_SEND` / `ACTION_SEND_MULTIPLE` (`image/*` & `text/plain`), CameraX + multi-page cropper & line selector, Clipboard paste, and offline ML Kit OCR + Review/Edit/Save flow
* [x] Build `Profile → Subject → Topic → Poems` syllabus library (`PoemItemEntity`, `MIGRATION_1_2`, `PoemStore`, `HomeScreen` Poems tab)
* [x] Implement `PoemMatcher` (line-by-line fuzzy + skip recovery), Memory/Blur + Hold-to-Peek UI, and full unit/AVD UI scenario tests
* [x] Complete `OcrDeviceTest` verification on Pixel 7a, obtain user approval, and squash-merge `feat/phase2-poems` into `master` *(live end-to-end kid recitation & UI feedback deferred post-exams)*

---

## Phase 3: Spoken TTS Feedback & Future Q&A Mode (`feat/phase3-tts-qa`)
* [ ] Implement `AndroidOfflineTtsEngine` (`en-IN` / `hi-IN`) behind `TtsEngine` for end-of-session mistake reading (verify any optional Sherpa-ONNX / Verba-TTS licensing first)
* [ ] Build multi-Q&A screenshot/text parser (`Q:` / `A:` confirmation editor) and TTS-led oral quiz flow
* [ ] Evaluate and package compact `Apache 2.0` / `MIT` semantic/SLM model (`all-MiniLM-L6-v2` INT8 / `SmolLM2`) via GitHub Releases for paraphrased answer checking
* [ ] Complete full scenario test suite, Play Store Families compliance check, confirm & squash-merge to `master`
