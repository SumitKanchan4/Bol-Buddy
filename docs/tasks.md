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

## Phase 3: Spoken Quiz Prompts, Random Tables & Bilingual Q&A (`feat/phase3-tts-qa` → `feat/phase3-qa`)
* [x] **Slice 3A:** Implement pluggable `AndroidOfflineTtsEngine` (`en-IN` / `hi-IN`, preferring local `QUALITY_HIGH` voices) behind `TtsEngine`, build Random Table Questions (`2–20` single shuffled or range, hands-free TTS→ASR turn-taking, Wait-on-Mistake, `Retry Missed Only`) + unit/device tests, verify on Pixel 7a, and squash-merge to `master`
* [x] **Slice 3B:** Add Room `MIGRATION_2_3` (`SubjectEntity.languageTag`, `StudyQuestionEntity` under `Profile → Subject → Chapter → Type`, and `PracticeSessionEntity` accuracy/subject metrics) + multi-page OCR/text parsers & editors for Q&A, Fill-in-the-Blanks, and Word Meanings + word-by-word `%` live 3-color grading (`>=80%` Green, `50–79%` Amber, `<50%` Red)
* [x] Squash-merge Slice 3B to `master` together with Phase 4 (live Pixel 7a check tracked under Phase 4)

---

## Phase 4: UX Rebuild, Progress Reports & Spoken Mistake Review (`feat/phase4-ux-reports`)
* [x] Rebuild child/parent UX across 4 tabs (`Home`, `Subjects`, `Reports`, `Settings`), privacy-safe multi-kid profiles (`Avatar Style`, `Active/Highest Class`, no `Sex`), dedicated `Tables` screen (`2–5`..`16–20` bands + stepper), `Room` `MIGRATION_3_4`, `Parent Lock`, Collectible Stickers, and offline Voice Dictate (`Q -> A`)
* [x] Implement `7D` / `30D` / `All` Current vs Historical Change Progress Reports (`ProgressReportEngine` + Compose `Canvas` trend chart) powered by `PracticeSessionEntity`
* [x] Add Finish-screen Spoken Mistake Review (`MistakeSpeechFormatter` + `TtsEngine` playback & `Auto-Read` toggle) + Play Store Families compliance & release R8/ProGuard verification (`:app:assembleRelease`)
* [x] Pass `BolBuddyDatabaseTest` (`v3 → v4`) and the UI tests on an emulator, confirm & squash-merge to `master`
* [ ] Live check by parent and child on the Pixel 7a

---

## Phase 5: Notebook UI from the Agreed Prototype ([ADR-017](decisions.md))
One branch per group of screens. The Phase 4 screens stay in use until replaced.
* [x] **Home and Books (`feat/notebook-home-books`):** target Android 16 (API 36); theme, fonts, notebook covers, slate, Mithu and page reading as shared parts in `ui/components`; Home pile (two most neglected chapters and the next table), class menu for past classes, KG to Class 12; chapter counts, mastered tables and open mistakes counted in SQL
* [x] **Backup switch ([ADR-018](decisions.md)):** the parent turns it on in `Settings`; only content, progress and settings are copied; restore checked on the emulator by removing and reinstalling the app
* [x] **App language and female voice (`feat/hindi-and-female-voice`, [ADR-019](decisions.md)):** English / Hindi switch in `Settings`, Hindi for Home, Books and page reading, female phone voice. Also fixes Home staying empty on the first start after installing
* [x] Learn it with Mithu: a chapter is read out before it is practised ([ADR-037](decisions.md))
* [x] Rename a chapter, rename or remove a subject
* [x] PDF files: choose the pages, then the same steps as for photos ([ADR-038](decisions.md))
* [x] A lesson for one single date ([ADR-039](decisions.md), database version 14)
* [ ] Hindi texts checked by a Hindi speaker, with a child
* [x] Google backup only when the phone encrypts it ([ADR-036](decisions.md))
* [ ] Backup and restore with a real Google account on two phones, also after the screen lock was off for a day
* [x] Play Store check: Google's rules, what ML Kit reports, draft Data safety answers ([store/play-check.md](store/play-check.md))
* [ ] Before release: correct the privacy text, privacy policy page, signing key and app bundle ([store/play-check.md](store/play-check.md))
* [ ] Live check of Home and Books on the Pixel 7a and on a low-cost phone
* [x] **Subject, Chapter and Tables pages ([ADR-020](decisions.md)):** chapters with "learnt" and where the child stopped, one card per way to practise, a real mix over the whole book, the tables slate; every answer is saved (database version 5). Checked on the emulators (Android 8 and 14). "Dictation" and "Plan it" join the Chapter page when those screens exist
* [x] **Practice pages for Q&A, Blanks, Word Meanings, tables and Poem, and the Result page ([ADR-021](decisions.md))**
* [x] **Practice page: Dictation ([ADR-022](decisions.md))**, spelled aloud (English) or tapped (English, Hindi)
* [x] **Plan ([ADR-023](decisions.md)):** weekly timetable, month with exams, "Plan it" on the Chapter page, today's plan on Home (database version 6). `Settings` moved under the child's name
* [x] Reminders of planned lessons, and exams with their chapters ([ADR-032](decisions.md), database version 11)
* [x] Exams this year: big exams with a date sheet, class tests, chapters added when they are known ([ADR-035](decisions.md), database version 13)
* [x] Reports down to a single item (ADR-025)
* [x] **"Who is studying?" and "For parents" ([ADR-024](decisions.md)):** one notebook per child, adding, changing and removing a child, all parent choices on one page, "Read every page aloud"
* [x] Mithu's voice with Kokoro ([ADR-016](decisions.md)): built, published as `models-v5` and checked on the emulator. Left: hear and time it on real phones
* [x] App icon, floating add button and settings on Home ([ADR-026](decisions.md))
* [x] Adding a lesson, designed anew: the writing framed on a full-screen photo, mixed pages sorted by the app, one page to correct and save ([ADR-028](decisions.md)). Left: a real microphone, and real book pages (short Hindi lines such as "नभ - आकाश" are sometimes missed; the best photo size differed from page to page in drawn tests, so it was left as it is)
* [x] Length of a planned lesson, plan by subject, chapter and what, and one line of status for books and chapters ([ADR-027](decisions.md), database version 8)
* [x] `Book` level and removal of values stored twice, with a migration. Also drops the unused columns `avatarKey`, `ageYears` and `highestClass`
* [x] Scanning handwritten notes: measured, not reliable enough offline yet, so they are read aloud ([ADR-031](decisions.md))

---

## Backlog (Future Enhancements)
* [x] Planned lessons done or missed in Reports ([ADR-034](decisions.md), database version 12). With the plan and the reminders this completes the parent-scheduled practice. Left out: lessons for one single date
* [x] Several books in one subject, database cleaned of what was stored twice ([ADR-029](decisions.md), database version 9)
* [x] Home and Subject page for Class 9 to 12 ([ADR-030](decisions.md))
* [x] Picture pages for KG ([ADR-030](decisions.md))
* [x] KG: 15 picture topics, downloaded only for a child in KG, and each word said once and clearly ([ADR-033](decisions.md))
* [ ] KG words a little slower ([ADR-033](decisions.md)); pictures for okra, cauliflower, guava and papaya
* [x] Handwritten pages: tested on real notebook pages, and read aloud by a person with the photo on the page ([ADR-031](decisions.md)). Left: a real voice reading long answers
* [ ] Optional English handwriting reader for phones with enough memory ([ADR-031](decisions.md))
