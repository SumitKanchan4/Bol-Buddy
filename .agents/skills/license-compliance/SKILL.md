---
name: license-compliance
description: >-
  Use before adding any Gradle dependency, AI/ML model, font, icon, audio clip,
  or third-party code, and before preparing a Google Play Store release.
---

# Commercial & Play Store License Compliance

BolBuddy may be published as a paid app on the Google Play Store for children. Every dependency and bundled/downloaded asset must be legally safe for commercial distribution.

## Allowed vs Blocked Licenses

* **Allowed:** `Apache 2.0`, `MIT`, `BSD-2-Clause`, `BSD-3-Clause`, `ISC`, `CC0` / Public Domain, and official Google Android/Play Services SDKs under standard Play Store terms (e.g., Jetpack, Room, ML Kit).
* **Allowed for fonts only:** `SIL OFL 1.1` (user-approved, ADR-017). Ship the licence text with the font and never sell the font on its own.
* **Requires Explicit User Approval:** Custom model terms with distribution/use-case riders (e.g., Gemma Terms of Use) or `CC-BY-4.0` assets requiring prominent attribution.
* **Strictly Blocked:** `CC-BY-NC*` (non-commercial), `GPL`, `AGPL`, `SSPL`, paid/proprietary SDKs with per-seat/runtime royalties, or any model/code with no clear license (e.g., currently `Verba-TTS-Indic-Zero`).

## Checklist

1. **Verify Upstream License First**
   * Check the exact `LICENSE` file or official model card (e.g., `alphacephei.com/vosk/models` confirms `vosk-model-small-en-in-0.4` and `vosk-model-small-hi-0.22` are `Apache 2.0`; avoid third-party community Vosk models carrying `AGPL`/`NC`).
2. **Record Attribution & Notices**
   * For every `Apache 2.0` / `MIT` / `BSD` dependency or downloaded model, log its name, version, license, and copyright notice so it appears in the app's **Open Source Licenses** screen (`NOTICE` compliance).
3. **Play Store Kids / Families Check**
   * Confirm zero ad SDKs, zero third-party analytics/telemetry, zero unapproved external network calls (only user-initiated/first-run model downloads from `SumitKanchan4/Bol-Buddy`), and clear offline privacy posture.

## Validation

* Document the license check in the PR/summary or [docs/decisions.md](../../../docs/decisions.md) before merging.
