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
| ADR-016 | App Voice | `Kokoro-82M` (`Apache 2.0`) voices `hf_beta` (Hindi) and `af_heart` (English) as an optional download behind `TtsEngine`; Android TTS stays as fallback | Active |
| ADR-017 | Notebook UI | Build every screen from the agreed notebook-and-parrot prototype; fonts `Baloo 2`, `Mukta`, `Kalam` (`SIL OFL 1.1`, user-approved) | Active |
| ADR-018 | Backup to Google | Content, progress and settings only; off until the parent turns it on; only encrypted (ADR-036) | Active |
| ADR-019 | App Language and Phone Voice | English / Hindi switch through `AppCompat`; Google's female voices, slower, with the phone's own engine as fallback | Active |
| ADR-020 | Saved Answers | One row per answer; "learnt" is the newest answer to each question, calculated, never stored | Active |
| ADR-021 | Practice Pages | A right answer goes on by itself; after a miss the page waits for the child; silence is never marked wrong | Active |
| ADR-022 | Dictation | Mithu says the word, the child spells it aloud or by tapping | Active |
| ADR-023 | Timetable | Lessons repeat every week; "done" is read from the practice, never stored | Active |
| ADR-024 | Children and Parents' Page | A child is a name and a class; a new class keeps the old books; the parents' page always asks a sum | Active |
| ADR-025 | Reports | From the whole child down to one question, always with the change; calculated from the answers, never stored; the words heard are kept | Active |
| ADR-026 | App icon, adding, settings | Mithu on a notebook page; one floating add button; gear on Home | Active |
| ADR-027 | Length of a planned lesson, status line | Ends with the question being asked when the time is over; weak questions first | Active |
| ADR-028 | Adding a lesson | Any way in, no question about the kind; the app sorts a mixed page and a person corrects it on one page | Active |
| ADR-029 | Books in a subject | Kid > Class > Subject > Book > Chapter > Item, nothing stored twice | Active |
| ADR-030 | Looks by class | KG picture pages, Class 1 to 8 notebook, Class 9 to 12 calm pages | Active |
| ADR-031 | Handwriting | Read aloud by a person beside the photo; no scanner was reliable enough offline | Active |
| ADR-032 | Reminders and exams | A counter in the notifications, without the permission for exact alarms; an exam has its own chapters | Active |
| ADR-033 | KG topics and clear words | 15 picture topics, downloaded only with a child in KG; each word a ready-made sound | Active |
| ADR-034 | Planned lessons in Reports | Done or missed, counted from the practice; a lesson keeps since when and until when it was planned | Active |
| ADR-035 | Exams this year | Big exams with a date sheet, class tests beside them; chapters are added when they are known | Active |
| ADR-036 | Encrypted backup | Sent only when the phone encrypts it: Android 9 and a screen lock | Active |
| ADR-037 | Learn it with Mithu | A chapter is taught card by card before it is practised; nothing is checked (ADR-042) | Active |
| ADR-038 | PDF files | Chosen pages are drawn as pictures and read like photos; no new library | Active |
| ADR-039 | Lesson on one day | "Every week" or "Only once" in the same form | Active |
| ADR-040 | Speaking blanks and meanings | Read all at once; a gap is tapped when it was not said; nothing is guessed | Active |
| ADR-041 | Learn it with Mithu on the chapter page | Mithu's speech bubble above a "Practise" heading, not one more practice card | Active |
| ADR-042 | How Learn teaches a card | Ask, a time to think, then the answer shown and said again; poems and dictation are only read | Active |
| ADR-043 | Downloading the packs | User-initiated data transfer job from Android 14, WorkManager foreground service before; a broken download continues | Active |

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

### ADR-016: Kokoro Voice for Mithu
* **Decision:** `KokoroTtsEngine` gives Mithu a `Kokoro-82M` voice for each language, both chosen by ear in a trial of four on the phone: Hindi `hf_beta` (speaker 32) at 0.9 of normal speed, English `af_heart` (speaker 3, Kokoro's best-rated voice, an American accent) at 0.85. The Hindi voices, `hf_alpha` of DeskBuddy too, sound poor in English. Speech is slowed by pauses between phrases (550 ms after a sentence, 250 ms after a comma) rather than by stretching the words, which at 0.75 drew every sound out. While the voice loads Mithu waits for it instead of starting in the phone's voice, and a phone that passed the speed test once is not tested on every start. It is an optional download (`tts-kokoro-v1`, 329 MB) offered in `Settings`. The phone's own voice (ADR-019) speaks until it is there, and wherever it cannot run.
* **Reason:** `Kokoro` is `Apache 2.0`, sounds the same on every phone, and our own pronunciation rules avoid the `GPL` `espeak-ng`; `Sherpa-ONNX` dropped it in 2.0.0, and we ship 2.0.3 (checked in the library itself). `Supertonic 3` is `OpenRAIL` (use restrictions) and `Phonon` Hindi is `CC BY-NC` (no paid apps).
* **Every phone:** Not offered below about 3 GB of memory. Each start measures how fast this phone makes speech; above 0.9 s of work per second of speech, after three tries, the phone's own voice speaks. No model names anywhere.
* **Speed:** Lines are cut at commas and each piece is kept in the cache folder (the app's own voice, never a recording). The words of an open page are made ahead, so the speaker button answers at once. The dictionary is sorted in the pack and searched in place: loading it took 11 of 17 seconds on the emulator.
* **Hindi sounds:** The usual sign for ड़ (`ɽ`) made पहाड़ा come out as पहादा. The voice learned `r.` for ड़ and `r.ʰ` for ढ़. Checked with our Hindi recogniser on 13 common words: 12 right instead of 3 (`hf_alpha` 12 instead of 1), and all numbers from 0 to 100. Still weak: सीढ़ी, and ड़ at the end of a word before another word. The INT8 model got 11 and was slower on a PC; not measured on a phone.
* **Published:** `models-v5` on 24 Dec 2026; downloaded and spoken with by the app on the emulator, which needs 0.72 to 0.74 s of work per second of speech. While the emulator was busy it measured 1.17 s and the phone's own voice spoke until the next start.
* **Before release:** measure on real low-cost phones.

### ADR-017: Notebook UI from the Agreed Prototype
* **Decision:** Replace the Phase 4 look screen by screen with the clickable prototype (https://claude.ai/artifact/9vYUP6uXN8XidZFEVZdGGR): subjects as covered notebooks, Tables as a slate, and Mithu the parrot who listens and speaks. Tabs become `Home`, `Books`, `Plan`, `Reports`; `Settings` keeps its tab until `Plan` is built. Past classes are an archive behind a dropdown. Dictation is spoken by the app and spelled by the child. The Phase 4 screens stay in use until their replacement is ready.
* **Fonts:** `Baloo 2` (headings), `Mukta` (text), `Kalam` (handwriting, added with dictation) under `SIL OFL 1.1`, which allows use inside a paid app.
* **Reason:** The user approved this design and did not like the earlier look. One screen group per branch keeps the app working throughout.

### ADR-018: Backup Is the Parent's Choice and Holds Only the Child's Work
* **Decision:** Use Android's own Google backup, off until the parent turns it on in `Settings` (the parent check always asks, even with `Parent Lock` off). `StudyBackupAgent` reads that switch; `res/xml/backup_rules.xml` and `data_extraction_rules.xml` limit the copy to the database and the settings. Turning it off replaces the cloud copy with an empty file at the next backup. A direct phone-to-phone copy always works, because it never reaches the cloud.
* **Reason:** A lost or broken phone must not lose a child's work. Before this, backup was on but never worked: the voice packs went over Android's 25 MB limit, so Android skipped all of it (`Size quota exceeded`, seen on the emulator). Voice packs are downloaded again at start.
* **Limits:** Android decides when to back up (about once a day, idle, on Wi-Fi) and only if backup is on in the phone's own settings, which an app cannot read. A new database file must be added to both lists.

### ADR-019: App Language Switch and a Female Phone Voice
* **Decision:** One switch in `Settings` (English / हिंदी) changes the pages and what the speaker button says, using Android's own app language through `AppCompat` (`Apache 2.0`). Without a choice, the app follows the phone. Pages built from the prototype are translated in `values-hi`; the older pages stay in English until they are replaced. Until Kokoro (ADR-016), the app prefers Google's female Indian voices.
* **Reason:** Many parents and children read Hindi, not English. Android does not say which voices are female, and the app had picked a male one by name, so their pitch was measured: 233 to 273 Hz for the ones now preferred, 134 to 169 Hz for the others.
* **Every phone:** The app asks for Google's speech engine, so phones of all brands sound alike, and Android falls back to the phone's own engine where Google's is missing. It speaks at 0.8 of normal speed for children.
* **Limits:** A phone's own engine (such as Samsung's) is not measured, so there the voice may still sound male. Language splitting is off in the app bundle, or Google Play would leave Hindi out on an English phone.

### ADR-020: Every Answer Is Saved, and "Learnt" Is the Newest Answer to Each Question
* **Decision:** Database version 5 adds `item_attempts` (one row per question answered or skipped, `MIGRATION_4_5`). A question is learnt when its newest answer was right, a poem when its last recital was at least 80%, and a chapter on the shelf when 80% of it is learnt. Chapter and book percentages are calculated from these rows, never stored.
* **Reason:** "Retry missed only" saves a round with just the missed questions, so a chapter judged by its last round would jump to 100% half-learnt. The same rows will feed Reports down to a single item.
* **Limits:** Practice done before version 5 has no single answers, so those chapters show "New" until they are practised again. Their history stays in Reports.
* **Changes to the prototype:** Changing and deleting moved into a "⋮" menu on the Chapter page, behind the parent check. The table ranges (`2–5`..`16–20`) and the 15 or 20 question choice of ADR-015 are replaced by "Any order" (the picked table) and "Mix 2 to N", 10 questions each.

### ADR-021: After a Miss the Page Waits for the Child
* **Decision:** One frame (`PracticePage`) and one result page (`ResultPage`) for all practice. Mithu asks and listening starts by itself, as before. A right answer goes on by itself: after 1.2 seconds, or 2.5 for a long answer, where the child may want to see which words were left out. After a wrong or skipped one Mithu says the answer and the page waits for "Say again" or "Next question". A repeated answer replaces the first one.
* **Silence:** If nobody speaks, the microphone rests and the page says so. It used to be marked as missed.
* **Long answers:** 80% is still enough to pass, but the answer now closes after a short silence, or at once when every word was said. It used to close in the middle of a sentence, so the child never saw 100%.
* **Stopping early:** Only questions that were answered count in the percentage. A round without any answer is not saved. Three stars need every question.
* **Tables:** "Any order" is asked by the same quiz (`StudyQuizItem.tableStep`); the second copy of engine, view model and screen is gone. The number rules moved unchanged to `TimesTableQuestions`. A table said in order ends by itself after the tenth line and shows its result on the slate.
* **Poem:** The lines are hidden from the start and appear as they are said; the round ends by itself after the last line. Phones before Android 12 cannot blur, so the letters become dots there. Only lines said right count in the score; before, a line said wrong counted too. The badges ("Super Star Cup") are gone: no page shows them.
* **Reason:** The agreed prototype lets the child look at a mistake before going on, and the app must never mark a child wrong on a guess. Speech recognition, matching rules and pass marks are unchanged.

### ADR-022: Dictation Is Heard, Spelled, and Checked Only When the Child Says So
* **Decision:** Mithu says the word twice. The child says the letters or taps them, sees them on the copybook lines, can fix them, and then taps "Check it". Nothing is marked before that, because the recogniser can mishear a letter. `Spelling` turns speech into letters and compares them; a missing letter does not spoil the ones after it.
* **Measured:** 185 recordings of words spelled by computer voices with our English recogniser. Letters right: 96% said in one flow, 94% with short pauses, 92% with long pauses. Whole words right: 80%, 66%, 56%. Most slips are letters that sound alike (B/P, K/G, A/E). So fixing by tapping is part of the page, not an extra.
* **Hindi:** Letters are tapped only. The Hindi recogniser writes whole words, so spoken Hindi letters were not tried.
* **Storage:** The word is saved once, as the question; `answerText` stays empty (`StudyQuestionType.hasAnswer`). No database change. Dictation is left out of "Practice all" and the book mix, because it has its own page.
* **Limits:** Not measured with real children, whose voices and accents differ. The list of sound-alike words was made from part of these same recordings, so new voices may do a little worse (without the list: 96%, 91%, 88%).

### ADR-023: The Timetable Repeats Every Week, and "Done" Is Read from the Practice
* **Decision:** Database version 6 adds `plan_items` (one row per lesson and weekday) and `exams` (subject and day), `MIGRATION_5_6`. A lesson is a chapter, one kind of practice in it, or a table (`PlanTarget`). It counts as done when it was practised that day, however little. Nothing about "done" is stored.
* **Home:** On a day with a plan, the pile shows that plan with the times, and what is done moves to the end. On a day without one, it stays as before: the most neglected chapters and the next table.
* **Settings:** `Plan` takes its tab (ADR-017). Settings opens from "For parents" under the child's name, still behind the parent check.
* **Changes to the prototype:** Exams are added by tapping a day in the month, because the prototype showed exams but no way to enter them. Later months can be opened. Every lesson and exam has a remove button that asks first. "Another time" opens the phone's own clock.
* **Lessons for one single date:** see ADR-039. Reminders and adding exams: see ADR-032.

### ADR-024: "Who Is Studying?" and "For Parents"
* **Decision:** Tapping the child's name opens one notebook per child. `Settings` and the menu under the name are gone: "For parents" holds the language, the children, the switches, the downloads, and privacy. Its door always asks a sum, so nothing inside asks again, not even the backup switch (ADR-018). `Parent lock` adds the same sum before books are changed or a child is added. A wrong answer brings a new sum.
* **A child is a name and a class.** Avatar and age are not asked any more, because nothing used them. Their columns, and `highestClass`, leave the database in the planned clean-up.
* **A new class never deletes anything.** The choice "delete the old class" (ADR-015) is gone: past classes are the archive the user asked for. Removing a child deletes all their work after a clear question. The only child cannot be removed.
* **Read every page aloud:** Off at first. When on, each page and each result is read once as it opens. It replaces "Auto-Read Mistakes on Finish".
* **Changes to the prototype:** Added the list of children with "Change", the backup switch, Mithu's voice, vibration, "Show what Mithu hears" and the licences. Left out "Remove" for the Hindi download.

### ADR-025: Reports from the Whole Child Down to One Question
* **Decision:** Four pages replace the old report: overview, one book (or all tables), one chapter or table, and in it every question, poem and table with its last 7 tries. All numbers are calculated from the saved practice when a page opens (`StudyReport`, `ReportDao`); none is stored. `ProgressReportEngine` is gone.
* **What the percent means:** Overview: how much was right in that time, where a lesson with more answers counts for more. Book page: how much is learnt now (ADR-020), and how much it was before the period.
* **What it is compared with:** The same number of days just before. If nothing was practised then, the first day of the period. Today is compared with the last day of practice, and All with the first month. The page always says which one it is.
* **Percent or right and wrong:** Only questions and answers, poems and tables can be nearly right, so only they show a percent and a chart. Blanks, meanings and dictation show a tick or a cross for the last 4 tries.
* **Storage:** Database version 7 adds `item_attempts.heardText` (`MIGRATION_6_7`): the words the app heard, never the sound. They show which part of an answer is missed most often, in the last 7 tries. Older answers have none. `mistake_records` is now written for tables and poems only, because the answers to questions are already in `item_attempts`.
* **"Needs help":** The kind of practice in one chapter with the most questions not right yet, at least 2. Its button starts exactly that practice. "Say it now" asks only that one question.
* **Changes to the prototype:** Bars are a darker blue, because the pale one had too little contrast (2.0:1, now above 3:1). Blanks show the missing word as the title and the sentence below it.
* **Speed:** Three years of made-up practice (52,608 answers), measured on a PC: 29 ms for the overview, 5 ms or less for every other query. With little practice, the optimised build on the emulator opens the page in 0.6 s the first time and 0.26 s after that. Not measured on a phone.
* **Limits:** Only the class the child is in now is shown, with the tables, which belong to every class.

### ADR-026: App Icon, and One Place for Adding and for Settings
* **Icon:** Mithu's head on a ruled notebook page, chosen by the user from three drawings. Drawn from `mithu_talk`, so there is no licence to track. One adaptive icon with a single-colour version for themed icons. The Play Store picture is `docs/store/play-icon-512.png`.
* **Adding:** Every page that can grow has the same gold button floating at the bottom right (`AddButton`). It replaces the buttons at the end of each page, which had to be scrolled to.
* **Settings:** A gear on Home opens "For parents", behind the same sum as before (ADR-024). The way through "Who is studying?" stays.

### ADR-027: Planned Lessons Have a Length, and the Status of a Chapter Is One Line
* **Choosing:** Subject, then chapter, then what in it, as three dropdowns, so a longer list needs no more room. The start opens the phone's own clock and the length has − and +. The small timetable shows the result and what is already planned. Only whole day columns can be tapped in it.
* **Length:** Database version 8 adds `plan_items.minutes` (`MIGRATION_7_8`), 5 to 120, 20 at first. Older lessons have none and go on to the last question. When the time is over the question being asked is finished and the result is shown (`LessonTime`). Such a lesson begins with new and weak questions, so ending early never leaves out the same ones. Tables and poems are said once through, whatever the length.
* **Status:** Percent learnt, times practised and the last day, on one line of the book's and the chapter's cover, counted from the saved practice. A mix of all chapters is not counted, because it belongs to no chapter.

### ADR-028: Adding a Lesson Never Asks What It Is
* **Flow:** Photo, gallery, voice, paste and shares all end on one page, "Is this right?". Each kind has its own form there, anything can be tapped and corrected, and the heading of a group is the dropdown to change its kind. When the app is not sure, the same page says so. A new kind needs one more entry in `LessonKinds`, not more room.
* **Sorting:** `LessonSorter` looks at every line by itself, helped by headings, numbers and punctuation. No model: it is quick, works offline and can be tested line by line. What it does not use is listed as "left out", never dropped silently. Speech is first written down as in a notebook (`SpokenLesson`), so there is one set of rules.
* **Photo:** The whole photo is read once. The frame only chooses which lines count, so moving it needs no second reading. ML Kit does not report the printed line of a blank and reads tables column by column. So `OcrLines.text` puts pieces beside each other back into one line, also on a tilted photo, and marks the gap (`LessonSorter.HOLE`).
* **Saving:** Only complete questions are saved, and the page says how many are not. A shared text has no chapter until someone chooses one. The language of an answer comes from its letters.
* **Replaces:** the crop, line-checkbox, poem-review and study-review screens of Phases 2 to 4.
* **Handwriting:** see ADR-031.

### ADR-029: Books inside a Subject, and Nothing Stored Twice
* **Levels:** Kid > Class > Subject > Book > Chapter > Item, as the idea asks. Database version 9 adds `books`; a chapter points to its book, and the view `chapters` gives its subject. The migration gives every subject one book without a title.
* **No extra step:** A single untitled book is never mentioned. Only "Add another book" in the menu of the Subject page divides a subject. It then also asks for the name of the book that holds the chapters so far. From then on the books stand on a shelf at the top, and "Mix all the chapters" means the open book.
* **Exams and reports** stay with the subject. Where a chapter is chosen or listed outside its book, the book's name stands in front of it.
* **Removed from the database:** stars total, streak, avatar, age, highest class, "clean run", the class of a practice, and the child of a question. They were not shown any more, or can be reached through the parent. No answer, mistake, poem, plan or exam is lost. The migration test builds real databases of version 6 and 8 and compares every row.
* **Sample chapters removed:** Every child used to get an empty "Rhymes" and "Poems" chapter. A new child now starts with the subjects only, and database version 10 (`MIGRATION_9_10`) deletes the old ones that were never used.
* **Names and removing:** A subject, book and chapter can be renamed, but not like a neighbour, because lessons are saved to a place by its name. Removing a subject takes its chapters, exams and practice with it. Tables and KG rounds belong to the child and stay. The last subject of a class cannot be removed.
* **Not merged:** `poem_items.profileId` and `practice_sessions.subjectId` stay. A poem may have no chapter, and a mix of chapters belongs only to the subject.

### ADR-030: Three Looks by Class
* **Decision:** KG gets picture pages, Class 1 to 8 the notebook pages, Class 9 to 12 the calm pages of the prototype. The class alone decides (`ClassCatalog.lookOf`); there is no setting.
* **Senior Home:** the next exam of the plan with the days left and how many chapters of that subject are learnt (80% as in ADR-020), today's lessons by the clock, and the three practised chapters with the least learnt. A chapter with nothing in it is not counted.
* **Senior Subject page:** the same page as for the other classes, without notebook paper.
* **KG Home:** Mithu and four pictures (words, poems, letters, numbers), up to five stars for what was finished today, no bottom bar. Books, Plan and Reports are small links for grown-ups.
* **KG practice:** Mithu says the word, the microphone opens by itself, three cards make a round. Nothing is marked wrong: a word not understood is said again, the arrow comes after two tries, and after three Mithu waits. Only cards that were heard are saved, so an unheard word lowers no report.
* **KG content:** Words in topics ([ADR-033](#adr-033-kg-topics-and-clear-words)); 26 English and 45 Hindi letters and the numbers 1 to 20, in `LittleLessons` and not in `strings.xml`, because both languages are taught whatever the language of the app. Pictures of letters and numbers are the phone's own emoji (version 5 or older, for Android 8), or drawings of our own.
* **KG matching compares sounds, not spelling** (`SoundsAlike`), because a single short word is often written down as another ("Son" for "Sun", "घरी" for "घड़ी"). Measured with computer voices, one try each: English words 79% (56% by spelling), letter with its word 89%, numbers 90%; Hindi words 68%, letter with its word 70%, numbers 90%. Another card was taken for the right one in at most 3%. A letter alone is heard too rarely (Hindi 6%), so its word is enough. Not measured with children yet.

### ADR-031: Handwriting Is Read Aloud by a Person
* **Decision:** The photo page also offers "Handwriting? Read it aloud". The photo stays on top of the speaking page; the question and its answer are said one at a time. It ends on "Is this right?" like every other way in. Pages scanned before it in the same batch are kept.
* **Turns:** "Questions and answers" is always said in turns now, also without a photo. Before, a long pause inside a question could shift every answer after it. The app moves on only after the last words are written down.
* **Language:** Chosen on the page, starting with that of the subject.
* **Measured** on 11 real notebook pages (5 English, 6 Hindi, probably one child), words exactly right:

| Reader | English | Hindi | Size |
|---|---|---|---|
| ML Kit, as in the app | 1-2% | 6-8% | in the app |
| PP-OCRv6 medium | 59% | - | 85 MB |
| PP-OCRv5 Devanagari | - | 5% | 18 MB |
| Qwen3.5 0.8B, looking at the photo | 81% | 17% | 0.7 GB |
| Qwen3.5 2B, looking at the photo | 93% | 48% | 2 GB |
| PaddleOCR-VL 1.8 | 91% | 58% | 1.8 GB |

* **On a Pixel 7a**, one page: 0.8B 41 s with 1.5 GB of memory, 2B 197 s with 3.2 GB.
* **Rejected:** repairing the scanned text with a small language model (English 59% to 67%, Hindi hardly better), and letting any model apply the teacher's red corrections. Their mistakes read like real sentences, so a child would learn them.
* **Later:** an optional English reader (0.8B) that writes a draft to correct, only on phones with enough memory.

### ADR-032: Reminders as a Counter, and Exams with Their Chapters
* **Reminder:** One notification per planned lesson of every child. It appears 15 minutes before and counts down by itself, so the time left is right even when the phone delivers it late. At 10 and 5 minutes it comes back if it was swiped away, and stays quiet if it is still there. At the start it says so; until that arrives the counter stays, because a sleeping phone may bring it some minutes late. A lesson already done that day has none.
* **Permission:** Asked for the first time the app opens (the user's choice), with one sentence on what it is for. "For parents" has the switch. When the phone no longer shows its question, the switch opens the phone's own settings.
* **Without `SCHEDULE_EXACT_ALARM`:** It needs a special setting of the phone, and Google wants it only where the exact minute matters. The phone may be late with other alarms, up to an hour on a sleeping phone, the more the longer ahead they were asked for. So the app asks for one alarm at a time and goes half of the way each time (`ReminderTimes.stepTowards`).
* **Exams:** Database version 11 adds `exam_chapters` (`MIGRATION_10_11`). An exam without any was about the whole subject (changed by ADR-035). Days left and "learnt" are counted, never stored, and shown on the plan, the subject, its cover and the senior Home.
* **Changes to the look:** The coming exams stand at the top of the plan, in the week and in the month. One add button asks "a lesson or an exam". Before, exams could only be added inside the month, below a second button.
* **Limits:** Some phone makers stop apps in the background, and then no reminder comes until the app is opened again.

### ADR-033: KG Topics and Clear Words
* **One word, said once:** The live voice (ADR-016) is clear in a sentence but not on a single word. So every KG word, letter and number is a sound made once on a computer: Mithu says it at the end of a sentence, only the word is kept, and our own recognisers check it. It plays on every phone, also without his voice pack. A word without a sound is said by the live voice.
* **Measured,** single words the recognisers understood: live voice, said once, English 21 of 41 and Hindi 19 of 41. Ready-made, all words, letters and numbers, heard again from the finished files: English 168 of 230 (195 nearly right), Hindi 156 of 270 (209 nearly right). A letter is judged together with its word.
* **Topics:** 15 topics with 175 pictures (`tools/kg_topics/words.tsv`) replace the mixed list of 42 words. Fruits, vehicles and animals come with the app. All 15 are one pack of 4.4 MB, `kg-topics`, downloaded by itself once a child is in KG and the phone is on the internet, so other families do not pay for it. A failed download is tried again with the next connection and whenever the app is opened, because battery saver cuts the app off when the screen goes dark; older topics stay until newer ones are complete.
* **Stars:** One for each finished round of a topic, in each language. They are counted from the saved rounds; the topic stands beside the language in `targetLabel`, so the database did not change. Rounds of the old mixed list still count for the reports and the stars of that day, not for a topic.
* **Pictures:** Noto Emoji, exactly version 2.042, which is Apache 2.0. Newer versions have an Open Font License file, which we allow for fonts only. Colours, shapes, days, big and small, up and down are our own drawings (`draw.py`).
* **A new word:** Add it to `words.tsv` and with its sounds to `tools/kg_voice/sounds.tsv`, run `make_sounds.py`, listen to the weak ones in its report, run `make_pack.py`, publish the pack and put its size and SHA-256 into the manifest.
* **Not done yet:** The words are a little fast (feedback of 27 Dec 2026). The weakest are to be made again then: key, tea, tongue, heart, kiwi, potato, ईख, ऊन, छह, घड़ी, चाय, नहाना. Not measured with children.

### ADR-034: Planned Lessons in Reports
* **What:** Reports shows "9 of 12 done" for the chosen period, and behind it every planned lesson, day by day, as done or missed. It never changes a learning percentage, and Home and the plan do not speak of missed lessons.
* **Rule:** Any practice of the lesson on the same day is enough, as on the plan (`PlanTarget.isDoneBy`). A lesson counts only when its time and length are over. A lesson moved on the day itself counts once, at its new time.
* **History:** Database version 12 adds `addedAtEpochMs` and `removedAtEpochMs` to `plan_items` (`MIGRATION_11_12`). A lesson taken out or moved keeps its row, so earlier weeks stay true. Done or missed is counted, never stored. Lessons planned before this version count from the update, because their start was never saved.
* **Limits:** Deleting a chapter also deletes its planned lessons from the history. As everywhere in Reports, only this year's class is shown.
* **Left out:** Telling the parent about a missed lesson.

### ADR-035: Exams This Year
* **Why:** Indian schools hold three or four big exams a year and class tests in between, and parents often get the dates at the start of the year. The old form took five or six taps for each exam. It replaces the exam form of ADR-032.
* **Pages:** "Exams this year" lists the big exams and the class tests. The usual four come in one tap and can be renamed or removed. A big exam opens as a date sheet: the calendar stays open, one subject is marked, a tap on a day saves it and marks the next subject. A class test needs a subject and a day.
* **What will be asked:** "Chapters not added yet" (the start), some chapters, or the whole subject. "Learnt" is shown only when it is known. Two weeks before an exam the plan asks for missing chapters.
* **What the child sees:** Home and the plan show the nearest big exam and the class tests before its end, never the whole year. While only the dates are known, the days are counted to its first day.
* **Data:** Database version 13 (`MIGRATION_12_13`) adds `exam_rounds`, and `roundId` and `isWholeSubject` to `exams`. `roundId` empty means a class test. Old exams become class tests and keep their chapters; those without any become "Chapters not added yet", because nobody can tell whether the whole subject was meant. An exam can be moved into a big one with "Part of".
* **Limits:** A subject has one day in a big exam. A second paper, such as an oral, is entered as a class test.
* **Left out:** Reading the dates from a photo of the school's date sheet, until it is measured on real ones.

### ADR-036: The Google Backup Runs Only Encrypted
* **Decision:** The backup of ADR-018 is sent only when the phone encrypts it with a key that Google does not have. That needs Android 9 and a screen lock. Without a lock the switch asks for one and opens the phone's page for it; on Android 8 it says that backup is not available.
* **Without encryption nothing is sent,** so the app does not overwrite an earlier encrypted copy when a parent takes the lock away for a while. Turning the switch off replaces the copy with an empty file.
* **Checked** on the emulator with Android's test service: an encrypted backup comes back after the database was deleted. That service drops the earlier copy when a backup sends nothing. Whether Google's real one does is not known.
* **How:** `StudyBackupAgent` decides from the flags of each backup. The encryption conditions of the XML rules are not used, because they would also stop the empty file.
* **Rejected:** Backing up lessons and plans without encryption and only names and progress with it. All of it is in one database, a plan also tells when a child studies, and it would need a second way to restore.
* **Limits:** No backup on Android 8 or without a lock. The app cannot see whether a backup really ran. A direct copy to a new phone always works.

### ADR-037: Learn It with Mithu
* **Why:** Practice asked at once. A child with nobody at home to read the lesson heard an answer only after missing it.
* **What:** The first card of every chapter. Mithu reads one question with its answer, one full sentence or meaning, one dictation word with its letters, or one poem, and lights up the line he is saying. Then he waits, so that the child can say it too. "Pause", "Hear it again", and a tap on a line reads from there. The last card leads to the practice. How each card is taught: ADR-042.
* **Order:** As in practice, new questions and those wrong the last time come first, so a long chapter need not be heard again from the start.
* **Not saved:** It is no practice, so it never counts as learnt, in Reports or as a done lesson in the plan.
* **Limits:** The line lights up, not each word: neither voice tells reliably which word it is at. A dictation word is shown here, on purpose; the dictation itself still never shows it (ADR-022). Tables are not included.

### ADR-038: Pages of a PDF Are Read Like Photos
* **Why:** Schools send notes and worksheets as PDF, mostly by WhatsApp.
* **How:** Android's own `PdfRenderer` draws a page as a picture; from there everything is as for a photo, also "Read it aloud". No new library. A PDF comes in by "A PDF file" or by sharing it with the app.
* **Which pages:** Small pictures to tap, at most 10 at a time as from the gallery. Up to 10 pages are all chosen at the start, of a longer file none. A single page opens at once.
* **Why not the text inside the PDF:** Android gives it only from version 15 on, scanned pages have none, and Hindi in older fonts comes out as wrong letters. Pictures work the same for all.
* **A page without writing** can now be left out, for photos as well. Before, it held up the pages after it.
* **Also fixed:** The scanner now and then loses the space after a dash ("shelter -a safe place"). That line is now read as a word with its meaning.
* **Privacy:** The file is copied into the app's cache, never sent, and removed by a later scan once it is a day old.
* **Limits:** A file with a password does not open; the page says what to do. One PDF at a time.

### ADR-039: A Lesson on One Day Only
* **Why:** "Revise Chapter 3 this Saturday", for example before a test, had no place in a timetable that repeats every week.
* **What:** The form for a lesson asks "Every week" or "Only once". Once shows a month instead of the week, with dots for what is planned already. Adding from the month starts with "Only once" and the marked day, adding from the week with "Every week".
* **Data:** Database version 14 adds `plan_items.onlyOnEpochDay` (`MIGRATION_13_14`), empty for all lessons there are. `weekday` stays filled, so one query and one order serve both kinds. Reports counts it once, on its day. The reminder is asked for even when the day is weeks away.
* **Beside a weekly one:** The same lesson may stand on the same day twice, at two times. Practising it marks both as done, and Reports counts one.

### ADR-040: Blanks and Meanings Are Read All at Once
* **Blanks:** Read one after the other, with no button between them. A few words after a sentence that stand in it exactly once are its missing word: pairs are found by their words, not their order, so a pause shifts nothing. "blank", "blanks" or "dash" still mark the gap. On "Is this right?" a sentence without a gap shows its words, and one tap makes the gap (`LessonSorter.gapChoices`). Two or more missing words are written in the form, and `LessonSorter.withGap` cuts them out, for every way in.
* **Meanings:** "brave means not afraid", one after the other. A pause after "means" keeps the pair. Only questions are said in turns (ADR-031).
* **Never guessed:** A blank without a gap is marked and not saved, so the child never reads the answer. A sentence without "means", or with two pairs in one breath, is listed as left out.
* **Reason:** "dash" and "blank" were said and missed: signal words must be known beforehand and heard exactly. One turn per blank or meaning was too slow.

### ADR-041: "Learn it with Mithu" Is Mithu's Speech Bubble
* **Decision:** On the chapter page Mithu sits beside a gold speech bubble, "Shall I read this chapter to you first?", with a ▶ Listen button. A "Practise" heading stands over the practice cards. Agreed in the prototype's chapter page first (ADR-017).
* **Access:** The whole bubble is one button, read as "Learn it with Mithu. He reads, you listen. Nothing is asked."
* **Reason:** As the first card in the list it looked like one more practice, though nothing is asked or marked (ADR-037).

### ADR-042: Learn Asks, Lets the Child Think, Then Shows
* **Why:** Read once, flat, with the answer already in it, a card taught nothing: no moment to think, nothing stood out.
* **How:** A question, a gap or a meaning is asked first ("The sun rises in the blank every day.", as a teacher reads it; "Brave. What does brave mean?"). Mithu then waits about 3 seconds while three dots fill; "Show me" ends it sooner. The answer appears in gold and is said in a sentence of its own ("The missing word is east!"), then the whole sentence once more, then "Your turn". A question's answer is read sentence by sentence as it shows. Poems and dictation words are only read, as before.
* **Expression:** Neither offline voice can stress a word or sound glad, so the feeling comes from the words and pictures: short pieces, the time to think before the answer, "?" and "!", little phrases that change from card to card, and Mithu's faces (talking, thinking, glad, waiting). A breath of 0.7 seconds between two pieces keeps one from running into the next. The phrases are in the lesson's language, which his voice speaks. Each is long enough not to be mumbled, and none has a "…" inside: the voice trails off at it and mumbles the word after it (a "what?" in a gap was lost so, and "hmm" was read as "hum").
* **Still not a test:** Nothing is heard or checked; a tap on a hidden line asks again and never gives the answer away. Without a voice the time to think still runs, so the answer shows.
* **Not done:** The voice does not slow down for the answer: that needs a speed for each piece in every voice and its sound cache. No motion; only colours and Mithu's face change.

### ADR-043: Packs Download in the Background and Continue Where They Stopped
* **Decision:** Mithu's ears and voice download as Google recommends for large downloads the user started (developer.android.com, "user-initiated data transfer" and "data transfer options", read 2026-12-30): a user-initiated data transfer job from Android 14, in its own `packs` job namespace so WorkManager never cancels it; on Android 8 to 13, WorkManager 2.12 (`Apache 2.0`) runs it as a `dataSync` foreground service. Both go on with the app closed and show the progress in megabytes in a notification, which is also shown, hidden, when notifications are off.
* **Resume:** What arrived is kept and only the rest is asked for (`Range`). A server that sends it all again is written from the start; an archive for another version of the pack, or one that fails its checksum, is thrown away.
* **Network:** Any network by default, VPNs included: a built network request leaves them out, and on a phone whose traffic all goes through a VPN the job waited for ever. Wi-Fi only can be asked for; the first run uses it.
* **Play:** Targeting Android 14 and up with a `dataSync` service in the manifest needs the foreground service declaration in Play Console (network transfer: download, with a video) before release. `FOREGROUND_SERVICE` is declared only up to Android 13. WorkManager's own database is not backed up (ADR-036).
* **Not done:** The Android 8 to 13 path has not run on a phone, only compiled. Speed is the network's: on the test phone one connection crawled at 5 to 48 KB/s for minutes, then ran at 6 MB/s.
