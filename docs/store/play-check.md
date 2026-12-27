# Google Play Check, 27 Dec 2026

Read on Google's own pages on that day and compared with the release build of `ecd973f`. Check again before each release.

## Fine as it is
| Rule | The app |
|---|---|
| New apps must target Android 16, API 36 ([since 31 Aug 2026](https://support.google.com/googleplay/android-developer/answer/11926878)) | Targets 36 |
| 16 KB pages; [updates without it are refused from 1 Feb 2027](https://developer.android.com/guide/practices/page-sizes) | All 18 native libraries are aligned to 16 KB, and `zipalign -P 16` passes. Not yet run on a phone or emulator with 16 KB pages |
| [Size](https://support.google.com/googleplay/android-developer/answer/9859372): 500 MB for the base, a warning above 200 MB | 102 MB for both processor types together; a phone gets one |
| [No program code from outside Google Play](https://support.google.com/googleplay/android-developer/answer/9888379) | Only voice models, sounds and pictures are downloaded, checked by SHA-256. Google's page speaks of dex, JAR and .so, not of data files |
| [Photos](https://support.google.com/googleplay/android-developer/answer/9888170) through the phone's own picker | Yes, no photo permission |
| [Families](https://support.google.com/googleplay/android-developer/answer/9893335): no advertising ID, location, phone number; no ads | None of them is asked for |
| [AI content policy](https://support.google.com/googleplay/android-developer/answer/13985936) | It is about generated content from prompts. Reading aloud and recognising speech are not named |

## Must change before release
1. **The privacy text is not correct.** "Zero analytics" (`privacy_promise`) is wrong once a page is scanned: ML Kit sends usage data to Google, see below. [Google makes us tell the users](https://developers.google.com/ml-kit/terms).
2. **Privacy policy:** none exists. It must be a [public web page, not a PDF](https://support.google.com/googleplay/android-developer/answer/9859455), linked in the store and in the app, there behind the parent check.
3. **Signing:** the release build has no signing key yet, and Play wants an app bundle (`.aab`).
4. **Version:** still `0.1.0`.

## What ML Kit sends (measured)
Emulator, offline, so that everything stayed in its queue (`com.google.android.datatransport.events`):
* Opening the app sends nothing. The queue appears with the first scan.
* 322 events, at most 134 bytes each. The readable parts are only the app's name, the ML Kit version, the language and a random number of this installation. No scanned text was found in any.
* With each event: phone maker, model, Android version and build, country, language, time zone, kind of network, mobile operator code.
* This agrees with [Google's own list](https://developers.google.com/ml-kit/android-data-disclosure): diagnostics and usage, over HTTPS, not given to others.
* It cannot be switched off, and the [Google APIs terms](https://developers.google.com/terms) (3a) forbid interfering with monitoring. So it is declared, not blocked.
* **Not settled:** the Families policy allows only SDKs that may be used in services for children. The ML Kit pages say nothing about children, neither yes nor no.

## Draft answers for the Data safety form
| Question | Answer |
|---|---|
| Does the app collect or share user data? | Collects: yes, only through ML Kit. Shares: no |
| Device or other IDs | Collected, optional (only when a page is scanned), for analytics |
| App info and performance: diagnostics | The same |
| App activity: app interactions | The same (which scan function was started) |
| Encrypted on the way? | Yes, HTTPS |
| Can users ask for deletion? | No. ML Kit's page names no way |
| Voice, photos, names, answers | Not collected: they are used only on the phone. For names and scores this depends on the backup, below |

**The Google backup** (off until a parent turns it on) holds names, books and scores. Google's pages do not say whether Android's backup counts as "collected". Data encrypted end to end does not count, and [the backup is encrypted that way](https://developer.android.com/identity/data/autobackup) on Android 9 and newer with a screen lock. Without a lock, or on Android 8, it is not. Choice: back up only when it is encrypted, or declare names and content as optional.

## Draft answers for the other declarations
* **Ads:** none. **App access:** no login; tell the reviewer that the parent check is a sum.
* **Target age:** all groups from "5 and under" to "16-17", because KG to Class 12 is served. The Families policy then applies.
* **Content rating:** the questionnaire in Play Console; no violence, no chat, no purchases in the app.

## The developer account
* A [personal account](https://support.google.com/googleplay/android-developer/answer/14151465) made after 13 Nov 2023 needs a closed test with 12 testers for 14 days without a break before the app can go public.
* Google shows the legal name, country and developer email. If the app earns money, [the full address too](https://support.google.com/googleplay/android-developer/answer/13628312).

## The law in India
The rules for children's data under the DPDP Act (a parent's verifiable consent, no tracking) are [reported to start in May 2027](https://www.legal500.com/firms/237811-saga-legal/c-india/news-and-developments/the-privacy-timer-starts-now-analysing-the-dpdp-rules-and-its-18-month-countdown). Whether they reach an app that keeps everything on the phone, and ML Kit's usage data, is a question for a lawyer.
