# BolBuddy

Offline-first Android voice practice companion for kids to recite Maths tables, poems, and Q&As with instant Red/Green visual feedback.

## Architecture
- `:app` — Jetpack Compose UI (Material 3) and navigation
- `:core:domain` — Pure Kotlin/JVM parsers (`IndianCadenceNormalizer`), session state machines (`TableSessionEngine`), and manifest contracts
- `:core:models` — GitHub Releases downloader, SHA-256 verification, and atomic model unpacking
- `:core:speech` — Offline streaming audio capture and `AsrEngine` (`vosk-android`) / `TtsEngine` abstractions
- `:core:data` — Room database and DataStore preferences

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
All bundled code and downloadable AI models use commercial-friendly permissive licenses (`Apache 2.0`, `MIT`, `BSD`, or Play Store-safe Google SDKs). Offline voice packs are hosted on GitHub Releases (`models/manifest.json`).
