# Crimson release licensing — inventory, shipped notices, and legal review

Status: **release blocker, not cleared.** This document records what an automated pass can
establish and what a human (ideally counsel) still has to decide. Nothing here is legal advice
or a statement that obligations are satisfied.

Last automated pass: 2026-12-11, branch head `ac331e3`, from CI run `48759176527`
(`foundation-build`, job `149894369720`).

## 1. Method (reproducible, offline)

| Evidence | How it is produced | What it proves |
| --- | --- | --- |
| Runtime dependency inventory | `crimson/ci/license-audit.init.gradle` → `:app:auditRuntimeLicenses` resolves `debugRuntimeClasspath` and reads each component's **POM** licence declaration. Published by the `foundation-build` job as gzip+base64 `::notice::` chunks and the `crimson-runtime-license-inventory` artifact. | Which components are on the runtime graph and what their POMs *declare*. It does not prove what bytes are embedded. |
| Packaged notice audit | `crimson/ci/apk-notice-audit.py` (reporting only; `--require` is the release gate) opens the built `app-debug.apk` as a zip, classifies licence/notice-named entries, scans small text entries for component attributions, and publishes a JSON artifact plus `::notice::` chunks. | What licence/notice material is **actually inside the APK**. |
| Source checks | `packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }` in `crimson/app/build.gradle.kts`; grep of `crimson/app/src/main/java` for any licences UI. | Which packaged files are deliberately stripped and that no in-app licences screen exists. |

Both tools need no Android SDK and no network, so they can be re-run offline. The APK itself
cannot be inspected from an environment without a JDK/Android SDK; that is why the packaged
audit runs inside CI against the real artefact.

## 2. Inventory result — 240 resolved runtime components

Licence declarations, grouped (POM-declared names normalised):

| Licence (as declared) | Components |
| --- | --- |
| Apache-2.0 (five different POM spellings) | 211 |
| Android Software Development Kit License (Firebase/GMS/reCAPTCHA) | 15 |
| BSD-3-Clause (Readium toolkit) | 3 |
| MIT (`checker-qual`, `jsoup`) | 2 |
| Play Core SDK Terms of Service / Play Integrity API Terms of Service | 1 + 1 |
| UnRar License (`com.github.junrar:junrar:8.1.2`) | 1 |
| **UNKNOWN** (POM parent-only, no licence element) | 6 |

Directly relevant components:

| Component | Version | Declared licence | Note |
| --- | --- | --- | --- |
| `org.readium.kotlin-toolkit:readium-{shared,streamer,navigator}` | 3.0.0 | BSD-3-Clause | Binary redistribution requires the copyright notice, conditions and disclaimer to be reproduced in the distribution materials. |
| `androidx.media3:media3-*` (8 modules) | 1.3.1 | Apache-2.0 | Apache-2.0 §4(d): propagate the NOTICE file of any artefact that ships one. |
| `com.google.android.exoplayer2`/`exoplayer-*` (11 modules) | 2.19.1 | Apache-2.0 | Legacy ExoPlayer is still resolved (Readium navigator), so the APK carries **two audio stacks**; notices/size must cover both. |
| `com.github.junrar:junrar` | 8.1.2 | **UnRar License** | Restrictive and specific: redistribution is free of charge but the licence forbids using the code to develop a RAR-compatible *archiver*. CBR read-only support must be reviewed against that wording, and the licence text must ship. |
| `io.github.oothp:pdfium-android` | 1.9.5-beta01 | Apache-2.0 (declared) | The artifact wraps the native `libpdfium.so`; PDFium itself is BSD-3-Clause Chromium code with its own third-party notices. The declared POM licence is **not** sufficient provenance. |
| Firebase/GMS/reCAPTCHA (15 modules) | — | Android SDK License | Google terms, not OSS; distribution and data-handling review required. |
| `com.google.android.play:core-common`, `:integrity` | 2.0.3 / 1.3.0 | Play ToS | Same class of non-OSS terms. |
| `com.google.code.gson:gson` | 2.10.1 | Apache-2.0 (licence only on the parent POM) | Parent-derived licence; confirm text is shipped. |
| `joda-time`, `io.grpc:*`, `io.perfmark`, `okhttp`, `okio`, `coil`, `kotlin-stdlib`, `kotlinx-coroutines-*`, `androidx.*`, `timber`, `javax.inject` | — | Apache-2.0 | NOTICE propagation still applies per artefact. |
| `org.checkerframework:checker-qual`, `org.jsoup:jsoup` | 3.37.0 / 1.17.2 | MIT | Reproduce the MIT notice. |

**UNKNOWN (6) — provenance gap:** `com.google.guava:guava:32.1.3-android`,
`com.google.guava:failureaccess:1.0.1`, `com.google.guava:listenablefuture:9999.0-empty-to-avoid-conflict-with-guava`,
`com.google.protobuf:protobuf-javalite:3.25.1`, `org.slf4j:slf4j-api:2.0.17`,
`org.codehaus.mojo:animal-sniffer-annotations:1.23`. Their POMs declare the licence only on a
parent that the audit could not attribute. Commonly Apache-2.0 (Guava, protobuf) and MIT (slf4j,
animal-sniffer), but this pass did **not** confirm it from a primary source — treat as unverified.

**Also missing from the inventory:** `com.android.tools:desugar_jdk_libs:2.0.4` is declared as
`coreLibraryDesugaring` but does not appear in `debugRuntimeClasspath` resolution. It is
redistributed inside the app, and its licence (GPL-2.0 **with** the classpath exception) has
different obligations from everything else here. This is a real gap in the audit's coverage, not
an absence of the dependency.

## 3. Notices actually shipped (from the real APK)

Source: `crimson-apk-notice-audit` report published by `foundation-build` in run
`48788756642` (head `926ad95`). The APK is 57,590,383 bytes with 1,951 zip entries.

Only **four** notice-bearing entries exist in the whole APK:

| Entry | What it covers |
| --- | --- |
| `assets/licenses/UNRAR-LICENSE.txt` | Junrar / UnRar — the only notice the app itself ships from `crimson/app/src/main/assets/licenses/` |
| `assets/readium/readium-css/fonts/LICENSE-AccessibleDfa` | Bundled Readium CSS font |
| `assets/readium/readium-css/fonts/LICENSE-IaWriterDuospace.md` | Bundled Readium CSS font |
| `okhttp3/internal/publicsuffix/NOTICE` | OkHttp public-suffix data |

Attribution keywords found inside packaged text (11 small text entries were scanned):
`junrar` → the UnRar licence asset; `readium` → `assets/readium/readium-css/ReadMe.md` (the CSS
readme, **not** the toolkit's BSD-3-Clause licence); `firebase` → `res/raw/firebase_common_keep.xml`
(a keep rule, not a notice).

**No packaged attribution was found for:** `media3-exoplayer` (Media3 1.3.1 and ExoPlayer2
2.19.1), `pdfium`, `androidx`, `kotlin`.

Related facts established from source:

- There is **no in-app open-source licences screen**; nothing in
  `crimson/app/src/main/java/com/crimsonlibrary/app` renders licence text, so the UnRar asset is
  shipped but never shown or exported to the user.
- `packaging.resources.excludes` strips `META-INF/AL2.0` and `META-INF/LGPL2.1`, so those markers
  do not ship even where a dependency provides them.
- The repository has a 70-file notice collection in `crimson/third-party-notices/` (including
  `readium-css-bsd-3.txt`, `guava-apache-2.txt`, `nanohttpd-bsd-3.txt`) plus
  `crimson/READIUM-LICENSE.txt`, but **none of it is wired into `sourceSets` or assets** — it is
  documentation only and does not reach the APK.
- Wildcard component matching in the audit is deliberately loose (`media3` matches
  `androidx.media3`), so "missing" means "no text mention anywhere in the packaged small text
  entries", not "the class is absent". Entry-name classification covers licence/notice names in
  any directory, including extension-less `META-INF/LICENSE` files.

Conclusion: the APK currently satisfies the UnRar licence-text obligation and the two font
licence obligations, and arguably nothing else. BSD-3-Clause (Readium toolkit), Apache-2.0 NOTICE
propagation (Media3, ExoPlayer2, Kotlin, AndroidX), MIT (jsoup, checker-qual) and the PDFium
native licence are **not** evidenced as shipped.

## 4. What a human must still do (legal review)

1. Decide the delivery mechanism for attributions: in-app licences screen (e.g. AboutLibraries),
   a packaged `assets/` notices file, or both — then confirm the chosen mechanism survives the
   `packaging` excludes.
2. Reproduce the Readium BSD-3-Clause text, the MIT texts (`jsoup`, `checker-qual`, and — once
   verified — `slf4j`, `animal-sniffer`), and the Apache NOTICE file(s) from Media3 and ExoPlayer2.
3. Obtain primary-source licences for the six UNKNOWN components and for
   `com.android.tools:desugar_jdk_libs` (GPL-2.0 + classpath exception) and record them here.
4. Review the UnRar licence against CBR support: does a read-only comic reader fall inside
   "cannot be used to develop a RAR-compatible archiver"? Is shipping `junrar` acceptable at all,
   or must CBR be dropped/outsourced?
5. Review the PDFium wrapper: confirm the AAR's declared Apache-2.0 is accurate for the native
   library and add PDFium/Chromium third-party notices.
6. Review Google terms (Firebase, GMS, Play Core, Play Integrity, reCAPTCHA) for a distributed
   build, including whether any of them restrict distribution outside Play.
7. Sign off the release notes/NOTICE bundle and record the sign-off date and reviewer here.

## 5. Not verified by this pass

- No APK was opened outside CI (no JDK/Android SDK in the working environment, and the CI
  artefact blob host is unreachable from it). The notice findings come from the CI step, which
  audits the real 57.6 MB artefact and publishes the JSON as an annotation plus an artefact.
- The audit reads entry names and small text entries only. It does not read `classes.dex`, so it
  cannot prove which code contributed an entry, and it cannot see notices embedded inside
  compiled resources or native libraries.
- POM declarations are not proof of what is embedded; nothing here was checked against binary
  contents beyond the packaged-notice keyword scan.
- No Play Console / distribution-channel validation was performed.
