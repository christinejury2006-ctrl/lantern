# Licence provenance dossier

Every licence claim below was checked against a primary source, not against another
tool's summary. This document records the version, the source, what was verified, the
obligation that follows, and what is still open. **It is not a legal opinion and the
project has no clearance from counsel.**

Retrieved 2026-12-11. Cobbled from the GitHub REST API (the only network reachable from
the build environment); the canonical Maven Central artefacts were **not** downloaded
there, so packaged bytes are evidenced by CI (`crimson-apk-notice-audit` and
`crimson-runtime-license-inventory`), while texts and POM declarations are evidenced by
pinned upstream tags.

Archived evidence in this repository:

| Artefact | Contents |
| --- | --- |
| `crimson/third-party-notices/primary/` | Verbatim upstream licence texts, named by licence and project |
| `crimson/third-party-notices/primary/SOURCES.json` | For each text: repository, path, tag/ref, URL, sha256, byte count, markers checked, retrieval date |
| `crimson/third-party-notices/primary/PARENT-POMS.json` | For each parent-only declaration: the parent POM fetched, its coordinates and its `<licenses>` block |
| `crimson/app/src/main/assets/licenses/` | The bundle that ships in the APK and is shown in the app |
| `crimson/ci/license-bundle.py` | Re-checks shipped texts against the archive and the archive against its recorded sha256 |

## 1. Verified components

| Component | Version | Declared by POM | Primary source verified | Obligation | Status |
| --- | --- | --- | --- | --- | --- |
| `org.readium.kotlin-toolkit:readium-shared`, `readium-streamer`, `readium-navigator` | 3.0.0 | BSD-3-Clause | `readium/kotlin-toolkit` `LICENSE` @ `3.0.0` → `bsd-3-clause-readium.txt` ("BSD 3-Clause License, Copyright (c) 2017, Readium") | reproduce copyright notice, conditions, disclaimer in binary distribution materials | **verified**, text ships |
| `androidx.media3:*` (8 modules) | 1.3.1 | Apache-2.0 | `androidx/media` `LICENSE` @ `1.3.1` → `apache-2.0.txt` | reproduce licence; reproduce NOTICE text if the artefact ships one (§4d) | **verified**; no NOTICE found in APK — see §3 |
| `com.google.android.exoplayer:*` (11 modules) | 2.19.1 | Apache-2.0 | `google/ExoPlayer` `LICENSE` @ `r2.19.1` — sha256 identical to the Media3 text | as above | **verified** |
| `com.github.junrar:junrar` | 8.1.2 | UnRar License | `junrar/junrar` `LICENSE` @ `v8.1.2` → `unrar.txt` ("cannot be used to re-create the RAR compression algorithm") | ship the licence text; state in documentation that the code may not be used to develop a RAR-compatible archiver | **verified**; shipped `UNRAR-LICENSE.txt` carries the same clauses without the ASCII-art banner (checked clause-by-clause by `license-bundle.py`) |
| `io.github.oothp:pdfium-android` | 1.9.5-beta01 | Apache-2.0 (declared) | native library is Chromium PDFium → `chromium/chromium` `LICENSE` @ `main` → `bsd-3-clause-chromium.txt` | BSD-3 text for the native library; beyond that, unknown wrapper notices | **partially verified — see unresolved U1** |
| `com.google.guava:guava` | 32.1.3-android | parent-only in the resolved POM | `guava-parent` `pom.xml` @ `v32.1.3`, `<licenses>` = Apache-2.0 | Apache-2.0 | **verified** (was UNKNOWN) |
| `com.google.guava:failureaccess` | 1.0.1 | parent-only | `failureaccess/pom.xml` declares parent `guava-parent:26.0`; `google/guava` `pom.xml` @ `v26.0` declares Apache-2.0 | Apache-2.0 | **verified** (was UNKNOWN) |
| `com.google.guava:listenablefuture` | 9999.0-empty-to-avoid-conflict-with-guava | parent-only | same parent; upstream describes it as an empty signalling artefact (`futures/listenablefuture9999`) | Apache-2.0 | **verified** (was UNKNOWN) |
| `com.google.protobuf:protobuf-javalite` | 3.25.1 | parent-only | `protocolbuffers/protobuf` `java/pom.xml` @ `v25.1` is `protobuf-parent:3.25.1`, `<licenses>` = BSD-3-Clause; text `LICENSE` @ `v25.1` → `bsd-3-clause-protobuf.txt` | BSD-3 text | **verified** (was UNKNOWN) |
| `org.slf4j:slf4j-api` | 2.0.17 | parent-only | `qos-ch/slf4j` `pom.xml` @ `v_2.0.17` declares MIT; `LICENSE.txt` @ same tag → `mit-slf4j.txt` | MIT notice | **verified** (was UNKNOWN) |
| `org.codehaus.mojo:animal-sniffer-annotations` | 1.23 | parent-only | `mojohaus/animal-sniffer` `LICENSE` @ `master` (MIT text) + parent `mojo-parent:98` declares "MIT license" | MIT notice | **verified** (was UNKNOWN) |
| `com.android.tools:desugar_jdk_libs` | 2.0.4 | *not on the resolved runtime graph* (applied by `coreLibraryDesugaring`) | `google/desugar_jdk_libs` `LICENSE` @ `master` → `gpl-2.0-with-classpath-exception-desugar.txt` (GPL-2.0 + classpath exception) | GPL-2.0 obligations on the library itself; classpath exception permits linking | **text verified, distribution question open — U2** |
| `org.jsoup:jsoup` | 1.17.2 | MIT | `jhy/jsoup` `LICENSE` @ `jsoup-1.17.2` → `mit-jsoup.txt` | MIT notice | **verified** |
| `org.checkerframework:checker-qual` | 3.37.0 | MIT | `typetools/checker-framework` `checker-qual/LICENSE.txt` @ `checker-framework-3.37.0` → `mit-checker-qual.txt` | MIT notice | **verified** (the repository root licence is GPL-2.0 for the framework; the qualifiers artefact ships its own MIT text) |
| AndroidX, Kotlin 1.9.24, kotlinx-coroutines 1.8.1, gson 2.10.1, OkHttp 4.12.0, Okio 3.8.0, Coil 2.6.0, Timber 5.0.1, Joda-Time 2.12.7, gRPC 1.62.2, perfmark 0.26.0, `javax.inject:1` | as resolved | Apache-2.0 | the Apache-2.0 text is byte-identical across three independently fetched upstream tags (Media3, Guava, ExoPlayer2), so one shipped copy is the same text | Apache-2.0 | **verified by family**, individual copyright lines not read for each of these |
| Firebase (20 modules), `com.google.android.gms` (9), Play Core, Play Integrity | as resolved | "Android Software Development Kit License" / Play ToS | not OSS — no licence text to fetch | contractual terms, not licence notices | **open — U3** |

## 2. What actually ships, and how it is proven

1. `crimson/ci/license-bundle.py` (run in CI and as a self-check) proves the in-app
   catalogue and `assets/licenses` are the same set, that each shipped text still matches
   its archived upstream copy, that the archive still matches its recorded sha256, and
   that every tracked component is attributed in `NOTICES.txt`.
2. `crimson/ci/apk-notice-audit.py --bundle-dir … --require` proves, against the built
   APK, that every catalogued licence file is really packaged (file by file, not just by
   keyword) and that each tracked component has packaged attribution evidence; it fails
   the build on a missing or uncatalogued file. At head `c54068f` it reported 11/11 files
   packaged in a 57,629,594-byte APK with 1,961 entries and no gaps.
3. `LicensesScreenTest` (instrumentation, API 29 emulator) proves the bundle is reachable
   and readable on a device: every catalogued document is listed, the index and the
   Apache-2.0 text render, rows carry accessible descriptions, and the screen closes.
4. `LicenseBundleTest` (JVM) proves the catalogue and the packaged files agree, so a
   rename cannot silently drop a text that the screen would no longer show.

What remains unproven here: that the *contents of the shipped classes* match these
declarations. No decompilation or binary attribution analysis was performed.

## 3. Apache-2.0 §4(d) and NOTICE files — established from the artefacts

`auditEmbeddedNotices` (Gradle, run in CI) opens every resolved artefact and records the
licence/notice files it carries: **209 artefacts, 42 with licence or notice content**
(annotation `Embedded notices` on the `foundation-build` job; full JSON in the
`crimson-runtime-license-inventory` artefact). What matters for §4(d):

| Artefact | Carries | Reaches the APK? |
| --- | --- | --- |
| `joda-time-2.12.7.jar` | `META-INF/LICENSE.txt`, **`META-INF/NOTICE.txt`** | **No** — Android packaging drops jar-root/META-INF notice files, so the notice was copied verbatim to `assets/licenses/joda-time-NOTICE.txt` and now ships |
| `jsoup-1.17.2.jar` | `META-INF/LICENSE` | No, but the same MIT text ships as `mit-jsoup.txt` |
| `slf4j-api-2.0.17.jar` | `META-INF/LICENSE.txt` | No, same MIT text ships as `mit-slf4j.txt` |
| `checker-qual-3.37.0.jar` | `META-INF/LICENSE.txt` | No, same MIT text ships as `mit-checker-qual.txt` |
| `okhttp-4.12.0.jar` | `okhttp3/internal/publicsuffix/NOTICE` | **Yes** (public-suffix data notice) |
| Firebase AARs (20), Play Core/Integrity AARs | `third_party_licenses.txt` / `.json` | **No** — see U7 |
| Media3, ExoPlayer2, Readium, protobuf, Guava, gson, Coil, Kotlin | no NOTICE file inside the artefact | n/a |

Conclusion: exactly one dependency NOTICE file (Joda-Time) imposes a §4(d) obligation on
this build, and it is now shipped. The claim is backed by the artefact scan, not assumed.

## 4. Unresolved questions (legal review required)

- **U1 — PDFium wrapper.** `io.github.oothp:pdfium-android:1.9.5-beta01` declares
  Apache-2.0, but no repository exists at the coordinate's implied GitHub location
  (`oothp/pdfium-android` → 404). The wrapper's own notices, its build provenance and the
  completeness of Chromium third-party notices for the embedded `libpdfium.so` are
  unverifiable from here. Options: obtain the wrapper's source/bundle, switch to a
  maintained wrapper with published sources, or drop PDF rendering from the release.
- **U2 — desugaring.** `desugar_jdk_libs` is GPL-2.0 with the classpath exception. The
  exception is widely understood to permit linking, but nobody has confirmed that
  redistributing a desugared APK is acceptable for the intended channel, and the licence
  text is now shipped so a reviewer can decide.
- **U3 — Google terms.** Firebase, GMS (including reCAPTCHA) and Play Core/Integrity are
  contractual, not OSS. Confirm the terms permit the distribution channel and match the
  app's privacy statements.
- **U4 — UnRar and CBR.** The licence forbids using the code to develop a RAR-compatible
  archiver. Crimson only extracts, and the required statement is in `NOTICES.txt`, but a
  human must confirm that a CBR reader is inside the permitted use.
- **U5 — Apache NOTICE propagation.** Resolved for the OSS dependencies: only Joda-Time
  ships a NOTICE, and it is included (see §3). Still open for the Firebase and Play
  artefacts (U7).
- **U7 — Firebase/Play third-party licence bundles.** Twenty Firebase AARs and the two
  Play AARs carry `third_party_licenses.txt`/`.json` that Android packaging does not put
  in the APK. Their terms may require shipping them. Extracting them automatically is the
  obvious follow-up: a Gradle task could copy every embedded `third_party_licenses.*`
  into `assets/licenses/` and the bundle checker would then cover them unchanged. Not done
  in this pass because it needs a reviewed decision about which Google texts may be
  redistributed verbatim.
- **U6 — distribution channel.** No Play Console or other channel was validated; the
  bundle has never been reviewed as it will appear to an end user on a store page.

## 5. Honest status

Verified with primary sources: Joda-Time's §4(d) notice (fetched from the tag and
shipped), Readium (BSD-3), Media3 and ExoPlayer2 (Apache-2.0),
protobuf-javalite (BSD-3), Guava family (Apache-2.0), SLF4J (MIT), checker-qual (MIT),
jsoup (MIT), animal-sniffer-annotations (MIT), desugar_jdk_libs (GPL-2.0 + CPE), and the
UnRar text. Shipped and mechanically checked: nine licence texts plus a notices index,
reachable in-app on an emulator and packaged in the APK.

Not verified: the PDFium wrapper's provenance and Chromium third-party notices, the
Google contractual terms, the legal sufficiency of the UnRar statement, and anything
about redistributing a desugared build. **Release licensing is not complete; it is
documented, attributed and testable.**
