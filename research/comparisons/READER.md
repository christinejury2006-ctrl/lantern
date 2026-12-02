# Reader comparison

| Aspect | BookFusion | BookOrbit | PocketBook | Moon+ | Kavita | Lore |
|---|---|---|---|---|---|---|
| Engine | proprietary web/native [UNK] | Foliate-js (paginator = CSS columns) [OBS] | proprietary, PDF Reflow [DOC] | proprietary [UNK] | web readers: single/double/webtoon [DOC] | native EPUB/PDF, page turn |
| Page modes | paginated + vertical scroll [DOC] | paginated + scroll (Foliate) | scroll modes | 5 flip animations + 5 auto-scroll modes | single/double/webtoon | page turn |
| Anchoring | proprietary | EPUB CFI (`epubcfi.js`) [OBS] | proprietary | page numbers | chapter/page | ? |
| Annotations | highlights+notes, export CSV/MD/HTML/PDF [DOC] | Foliate overlayer [OBS] | highlights/notes | highlight/annotation/dictionary | annotations/bookmarks | bookmarks |
| Typography controls | themes/fonts [DOC] | Foliate CSS | fonts/colours/margins [DOC] | deepest: 10+ themes, hyphenation, justify, edge-fade | themes | page themes/fonts |
| TTS | standard + realistic (tier) [DOC] | Foliate `tts.js` | built-in TTS | TTS (Pro shake-to-speak) | ○ | ○ |
| Statistics | reading activity (social) | ? | light | per-book time+speed ● | progress tracking | ○ |

**Conclusion:** Foliate-js (BookOrbit) is the only borrowable, inspectable engine and it is licence-clean to vendor; Moon+ defines the *interaction ceiling* (gesture remapping, edge brightness, flip/scroll modes, stats) that Crimson's UI must reach on top of it.
