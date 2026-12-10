# Phase 1 format-engine decision: MOBI and AZW3

Status: evaluation complete; implementation not started.

## Decision

Use **libmobi** as the leading parser candidate for DRM-free MOBI and KF8/AZW3 imports. Do not add a filename-only "supported" flag or route these files into the TXT reader. Import recognition, parsing, resource extraction, reader presentation and progress persistence must land as one feature path.

Upstream: https://github.com/bfabiszewski/libmobi

## Why libmobi

The upstream project documents support for legacy PalmDOC/PDB, Mobipocket/PRC/MOBI, KF8/AZW/AZW3 and AZW4. Its raw-HTML reconstruction path exposes document markup and resources such as links, CSS, images and fonts, which gives Crimson a practical bridge into the existing offline HTML reader model. It is a C99 library and upstream states that it builds on Android.

The upstream README lists LGPL-3.0-or-later. Before shipping, Crimson must include the applicable notices and source offer/source access required by the selected distribution model. Prefer a separately packaged shared native library rather than silently static-linking it; have the final packaging checked against the exact LGPL obligations. No upstream code is copied into Crimson by this decision record.

## Android integration plan

1. Pin a reviewed libmobi release/commit and retain its license, copyright notices and source archive.
2. Build the native library for every ABI actually shipped by Crimson. Use the Android NDK and CMake/Gradle externalNativeBuild only after validating the upstream build configuration; upstream describes CMake as an alternative build path that is less regularly tested than its autotools path.
3. Add a narrow JNI boundary. Kotlin passes a private imported file path; native code returns bounded metadata, a reconstructed HTML entry point and an allow-listed set of extracted resources. Do not return arbitrary archive paths or trust filenames from the book.
4. Keep extraction in a private per-book directory with entry-count, total-expanded-size, per-resource-size and path-traversal limits. Reject symlinks and paths escaping the book directory. Clean partial output after parse failure.
5. Render the reconstructed HTML through the existing offline HTML bundle reader, with JavaScript and network access disabled. Persist the extracted content as a cache, not as a replacement for the original source file.
6. Initially reject DRM-protected/encrypted content with a clear explanation. Do not implement DRM circumvention or request account/device credentials.
7. Add fixture coverage for legacy MOBI, KF8/AZW3, hybrid files, malformed headers, oversized expansion, invalid resource paths and encrypted files. Verify actual chapter text and images on an emulator before marking either format verified.

## Support-state rules

- **Recognized** means the importer identifies the container, not that the reader can open it.
- **Parsed** means metadata and document structure are extracted.
- **Readable** means the reader opens the document and its local assets.
- **Verified** means representative real-world files pass import, reading, progress restoration and offline relaunch checks.

MOBI and AZW3 remain unsupported in the user-facing format list until the full path is implemented and verified.

## Other candidate considered

A Java library named lib-mobi is Apache-2.0 but its documented purpose is reading MOBI/AZW3 header metadata, not reconstructing a complete reading document. It is therefore not sufficient as Crimson's reader engine.

## References

- libmobi upstream README and API overview: https://github.com/bfabiszewski/libmobi
- Android NDK native build guidance: https://developer.android.com/ndk/guides
- Java header-only alternative: https://github.com/marcelmay/lib-mobi
