# Crimson release licensing — inventory, shipped notices, and legal review

Status: **not cleared — attribution is now implemented and verified, legal review is
outstanding.** This document records what an automated pass can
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

## 3. Notices actually shipped

The app now ships a licence bundle it did not ship before: `assets/licenses/` contains
`NOTICES.txt` plus ten licence texts, the in-app **Licences and notices** screen
(shelf → *Licences*) renders each one, and the build fails if any of them stops shipping.

What the bundle contains:

| File | Covers |
| --- | --- |
| `NOTICES.txt` | Index: every component, its licence, the obligation and the open review items |
| `apache-2.0.txt` | Media3 1.3.1, ExoPlayer2 2.19.1, AndroidX, Kotlin, coroutines, Guava, gson, OkHttp, Okio, Coil, Timber, gRPC, perfmark, javax.inject |
| `joda-time-NOTICE.txt` | Joda-Time 2.12.7's Apache-2.0 §4(d) notice, copied verbatim because Android packaging drops files that sit at a jar root |
| `bsd-3-clause-readium.txt` | Readium shared/streamer/navigator 3.0.0 |
| `bsd-3-clause-pdfium.txt` | Chromium/PDFium native library |
| `bsd-3-clause-protobuf.txt` | protobuf-javalite 3.25.1 |
| `mit-jsoup.txt`, `mit-checker-qual.txt`, `mit-slf4j.txt` | The three MIT licences |
| `gpl-2.0-with-classpath-exception-desugar.txt` | desugar_jdk_libs 2.0.4 |
| `UNRAR-LICENSE.txt` | junrar 8.1.2 (pre-existing) |

Previously shipped by libraries themselves and unchanged: two Readium CSS font licences
and OkHttp's public-suffix `NOTICE`.

Verified against the built APK at head `c54068f` (run `48802144638`, `foundation-build`
job): 57,629,594 bytes, 1,961 entries, 14 notice-bearing entries, and the bundle check
reported `11/11` expected files packaged with no missing and no uncatalogued file. The
audit runs with `--require`, so this build would have failed rather than shipped a gap.

How each claim is enforced, rather than asserted:

| Guarantee | Mechanism |
| --- | --- |
| The catalogue and the files are the same set | `LicenseBundleTest` (JVM) and `crimson/ci/license-bundle.py`, which also rejects uncatalogued files |
| Each shipped text is still the upstream text | `license-bundle.py` compares against the archived primary copy (byte-identical, or whitespace-normalised for reflowed text) and re-checks the archive's recorded sha256 |
| Every tracked component is attributed | `license-bundle.py` scans `NOTICES.txt` for 15 component families |
| The files are really in the APK | `apk-notice-audit.py --bundle-dir … --require` compares `assets/licenses/` against the APK file by file and fails on a missing or uncatalogued file |
| A user can actually read them | `LicensesScreenTest` (API 29 emulator) opens the screen, asserts every catalogued document is listed, renders the index and the Apache-2.0 text, checks the accessible description of a row, and closes the dialog |

`packaging.resources.excludes` still strips `META-INF/AL2.0` and `META-INF/LGPL2.1`, and
`crimson/third-party-notices/` is still repository documentation rather than packaged
asset — the shipped copy is `assets/licenses/`.

## 4. What a human must still do (legal review)

1. Read `NOTICES.txt` as a user would see it and decide whether the attributions are
   sufficient for the intended channel, including whether an in-app screen satisfies the
   "accompanying materials" wording of BSD-3/Apache-2.0 or whether a NOTICE file must
   also be exposed on the store listing.
2. Decide on the PDFium wrapper provenance (U1 in `license-provenance.md`): the declared
   Apache-2.0 cannot be traced because the coordinate has no reachable repository.
3. Decide on redistributing a desugared APK under GPL-2.0 + classpath exception (U2).
4. Confirm the UnRar restriction against CBR support (U4).
5. Confirm the Google terms for Firebase/GMS/Play (U3) and whether the Firebase
   `third_party_licenses.txt` bundles that their AARs carry must be shipped (U7).
6. Sign off the bundle, with date and reviewer, in this file.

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
