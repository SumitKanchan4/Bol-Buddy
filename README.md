# BolBuddy

Offline-first Android voice practice companion for kids to recite Maths tables, poems, and Q&As with instant Red/Green visual feedback.

## Architecture
- `:app` — Jetpack Compose UI (Material 3), CameraX + multi-page Compose crop/line-select scanner, ML Kit offline OCR (`Latin` + `Devanagari`), and `ACTION_SEND`/`ACTION_SEND_MULTIPLE` share receiver
- `:core:domain` — Pure Kotlin/JVM parsers (`IndianCadenceNormalizer`, `PoemTextNormalizer`), session state machines (`TableSessionEngine`, `RandomTableQuizEngine`, `PoemMatcher`), and manifest contracts
- `:core:models` — GitHub Releases downloader, SHA-256 verification, and atomic model unpacking (`en` + on-demand `hi` voice packs)
- `:core:speech` — Offline streaming audio capture (`Silero VAD` + AGC), `AsrEngine` (`Sherpa-ONNX` + English `Parakeet TDT-CTC 110M` / Hindi `IndicConformer` INT8), and `AndroidOfflineTtsEngine` (`TtsEngine`)
- `:core:data` — Room database (`version = 2` with `MIGRATION_1_2` adding `poem_items`) and DataStore preferences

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
