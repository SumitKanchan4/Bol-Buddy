# BolBuddy (Android) — Refined Product & Technical Blueprint

### 1. Core Concept & Goal

* **What it is:** An offline-first Android voice practice companion for kids that listens to them recite Maths tables, poems, and (in a future phase) question-answers, giving instant **Green (correct)** or **Red (missed / try again)** visual feedback.
* **Why it works:** Turns solo memorization into active, self-correcting study—kids can practice out loud independently while parents still get a clear summary of mistakes.
* **Personalization & Growth:** Built generally for kids with optional editable profiles (e.g., *Kiaan*), evolving into a structured local syllabus (**Profile → Subjects → Topics → Saved Content**) so families can build up practice material over time.
* **Language Scope (Current):** Strictly **Indian English (`en-IN`)** and **Hindi (`hi-IN`)** only. No other languages are targeted right now.

---

### 2. Main Modes & Features

#### Mode 1: Maths Tables (Phase 1 — MVP)
* **Range & Language:** Tables **2 to 20** in **Indian English** only (no Hindi tables for now).
* **Indian Cadence & Flexibility:** Recognizes standard Indian recitation (*"2 two-za 4"*, *"2 2 ja 4"*, *"2 three-za 6..."*) as well as plain counting (*"2, 4, 6..."*), normalizing kid pronunciations phonetically (e.g., `"to tuza for"` → `2, 2, 4`).
* **Smart Step Progression:** Defaults to **10 steps (`×1` to `×10`)** on a clean flashcard UI with progress dots. If the child starts directly at `2 × 2 = 4` (*"2 2 ja 4"*), the app auto-skips `×1` cleanly without flashing red.

#### Mode 2: Poem & Text Recitation (Phase 2)
* **Multi-Source Ingestion:**
  * **Image Input:** Snap a photo, pick from Gallery, or share an image directly from WhatsApp via Android Share Sheet (`ACTION_SEND`). Includes crop tools to isolate just the stanza.
  * **Text Input:** Share copied text via Android Share Sheet (`text/plain`) or paste directly from clipboard.
* **On-Device OCR (English & Hindi):** Extracts Latin (English) and Devanagari (Hindi) script offline using Google ML Kit Text Recognition v2.
* **Review, Edit & Save Flow:** After OCR or text paste, shows a quick confirmation screen to auto-detect language, fix OCR typos or line breaks, and save locally.
* **Syllabus Library:** Starts with a local **My Poems** library (Room/SQLite) for repeat practice, structured to expand into **Kid Profile → Subject → Topic → Saved Items**.
* **Line-by-Line Tracking & Peek Helper:** Follows the child's recitation line by line using fuzzy word matching and skipped-line recovery. Supports **Memory Mode** (hidden text) or **Blurred Text + Peek** button when stuck.

#### Mode 3: Spoken Mistake Feedback & Q&A Mode (Phase 3 / Future)
* **TTS Mistake Review:** Uses Text-to-Speech at the end of a session to read out what was missed or spoken incorrectly.
* **Interactive Q&A Practice (Future):**
  * Parses multiple **Question / Answer** pairs from shared screenshots or text (with a quick edit/confirm screen to verify `Q:` / `A:` boundaries).
  * **Oral Quiz Flow:** The app reads each question aloud via TTS, listens for the child's spoken answer for that specific question, tracks Green/Red status, and summarizes missed questions at the end.
  * **Lightweight Offline Checking:** Uses compact on-device models (tens to a few hundred MB—e.g., quantized sentence embeddings like `all-MiniLM-L6-v2` INT8 ~23 MB for semantic + keyword matching, or compact quantized SLMs like `SmolLM2-135M`/`Gemma 3 270M` ~150–300 MB via ONNX/LiteRT) instead of multi-GB LLMs.

---

### 3. Live Recitation Flow & Feedback UX

* **Primary Flow — Non-Blocking Continuous Listening:**
  * **Neutral Blue:** Listening quietly / waiting to start.
  * **Green Glow:** Child is reciting on track.
  * **Red Flash (Non-Blocking):** Triggered when a step/line is wrong or skipped, logging the error while continuing to track the child's natural pace so their recitation flow isn't broken; switches back to **Green** as soon as they are back on track.
  * **Manual Finish & Error Summary:** Tapping **Finish** ends the session and displays **total red flashes** plus a **specific breakdown of missed/wrong items** (e.g., `2 × 3 = 6` or missed poem lines).
* **Optional Practice Mode — "Wait on Mistake":**
  * A toggleable beginner mode that pauses on the current flashcard/line with a red glow until the child self-corrects.
* **Audio Safety (Visual-First):**
  * Uses **visual-only Red/Green screen glow** during active microphone streaming by default (preventing speaker chimes/buzzes from bleeding back into offline ASR).
  * Optional gentle haptic feedback, plus toggleable sound cues gated behind acoustic echo cancellation (AEC) or brief mic muting.

---

### 4. Kid-Friendly Experience & Motivation

* **Zero-Clutter UI:** Built in Jetpack Compose with large touch targets, high-contrast color transitions, and oversized readable numbers/text so a child can operate it alone.
* **Stars, Streaks & Clean Runs:** Error breakdown on the Finish screen is the primary feedback; lightweight **Stars & Streaks** (awarded for completing tables/poems with zero or fewer reds) provide gentle motivation.
* **100% Private & Offline Runtime:** Once models are downloaded, all voice recognition, OCR, and TTS run locally on-device—no cloud uploads, no ads, and works in areas with no internet.

---

### 5. Technical Architecture & Feasibility Guardrails

* **Offline Speech Recognition (Embedded Streaming ASR — Not Native `SpeechRecognizer`):**
  * *Why not Android `SpeechRecognizer`?* Native `SpeechRecognizer` frequently ignores `EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS` (cutting off after ~3–5s), plays disruptive system beeps on every restart loop, depends on users pre-installing Google offline packs, and has high error rates on children's higher-pitched voices.
  * *Chosen Approach:* Embed an offline streaming ASR engine (**Sherpa-ONNX** or **Vosk** + **Silero VAD**) for beep-free continuous listening, predictable silence handling, and custom Indian number/phrase normalization (`en-IN` in Phase 1; `hi` added in Phase 2).
* **Voice TTS & Verba-TTS (Indic-Zero) Evaluation:**
  * *Evaluation Finding:* **Verba-TTS-Indic-Zero** (`suryatk.in`, ~1.8M params / 7.6 MB, 12 languages including English & Hindi at 16 kHz) is currently a hosted research demo with **no publicly released downloadable weights or Android SDK**, and its author explicitly notes voices can sound robotic.
  * *Chosen Approach:* Abstract TTS behind a pluggable `TtsEngine` interface. Default to **Android built-in offline `TextToSpeech` (`en-IN` / `hi-IN`)** (with optional downloadable Sherpa-ONNX Piper/VITS voices if device packs are unavailable), keeping Verba-TTS-Indic-Zero as a future spike only if weights are released and clarity tests well for kids.
* **On-Device OCR:**
  * Google **ML Kit Text Recognition v2** (Latin + Devanagari) for English and Hindi extraction from camera photos or shared screenshots (either bundled in the APK for immediate zero-network use, or dynamically downloaded via Google Play Services to keep the base APK smaller).
* **Lightweight APK + GitHub Model Distribution:**
  * Keep the base APK light (~20–30 MB) by hosting downloadable offline AI models (ASR packs, optional TTS voices, and future compact Q&A models) on a **public GitHub repository / GitHub Releases**.
  * Models are downloaded once inside the app (e.g., over Wi-Fi on first launch or per-language/per-feature demand with SHA-256 verification) and cached locally so all subsequent practice is 100% offline.

---

### 6. Build Roadmap

* **Phase 1 (MVP):** Light base APK + GitHub download for `en-IN` streaming ASR model + Maths Tables (2–20, `×1–×10` with smart `×1` auto-skip) + Indian cadence normalizer + Non-blocking Red/Green Compose UI (+ optional Wait-on-Mistake toggle) + Finish summary (red count & mistakes) + optional kid profile & basic stars.
* **Phase 2:** Poem & Text Mode — Android Share (`image/*` & `text/plain`), Camera/Crop, Clipboard Paste, offline English + Hindi (`hi` ASR + Devanagari OCR) via GitHub-hosted Hindi model download, Review/Edit & Save screen, local syllabus storage (`Profile → Subject → Topic → Poems`), Memory/Blur + Peek helper.
* **Phase 3 (Future):** Pluggable offline TTS (`TtsEngine`) for spoken mistake feedback + Multi-Q&A extraction & oral quiz mode powered by TTS prompts and compact downloadable semantic/SLM models + full multi-kid syllabus management.
