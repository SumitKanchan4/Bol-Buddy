# BolBuddy

Offline-first Android voice practice companion for kids to recite Maths tables, poems, and Q&As with instant Red/Green visual feedback.

## Architecture
- `:app` — Jetpack Compose UI (Material 3) organized across 4 tabs (`Home`, `Books`, `Reports`, `Settings`), with the shared notebook look in `ui/components`, dedicated `Tables` screen, CameraX + multi-page Compose crop/line-select scanner, ML Kit offline OCR (`Latin` + `Devanagari`), offline Voice Dictate, Finish-screen spoken mistake review, and `ACTION_SEND`/`ACTION_SEND_MULTIPLE` share receiver
- `:core:domain` — Pure Kotlin/JVM parsers (`IndianCadenceNormalizer`, `PoemTextNormalizer`, `StudyTextParser`), session state machines (`TableSessionEngine`, `RandomTableQuizEngine`, `PoemMatcher`, `StudyQuizEngine`), `ProgressReportEngine`, `StickerProgressCalculator`, `ClassCatalog`, `MistakeSpeechFormatter`, and manifest contracts
- `:core:models` — GitHub Releases downloader, SHA-256 verification, and atomic model unpacking (`en` + on-demand `hi` voice packs)
- `:core:speech` — Offline streaming audio capture (`Silero VAD` + AGC), `AsrEngine` (`Sherpa-ONNX` + English `Parakeet TDT-CTC 110M` / Hindi `IndicConformer` INT8), and `AndroidOfflineTtsEngine` (`TtsEngine`)
- `:core:data` — Room database (`version = 4` with `MIGRATION_1_2`, `MIGRATION_2_3`, and `MIGRATION_3_4` adding privacy-safe kid profiles/classes, class-scoped `subjects`, `study_questions`, and session accuracy metrics) and DataStore preferences

## Documentation & Guardrails
- Product Blueprint: [docs/reefined-idea.md](docs/reefined-idea.md)
- Implementation Spec: [docs/implementation.md](docs/implementation.md)
- Delivery Tasks: [docs/tasks.md](docs/tasks.md)
- Decision Log: [docs/decisions.md](docs/decisions.md)
- Workspace Guardrails: [GEMINI.md](GEMINI.md)

## Build & Test
Requires OpenJDK 17+ (verified on OpenJDK 21) and Android SDK 35 (`local.properties` `sdk.dir`).

```bash
./gradlew test
./gradlew :app:assembleDebug
```

## Licensing
All bundled code and downloadable AI models use commercial-friendly permissive licenses (`Apache 2.0`, `MIT`, `BSD`, `CC-BY-4.0` with in-app attribution, or Play Store-safe Google SDKs). Offline voice packs are hosted on GitHub Releases (`models/manifest.json`).
