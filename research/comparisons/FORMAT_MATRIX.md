# Format compatibility comparison

| Format | BookFusion | BookOrbit [OBS list] | PocketBook | Moon+ | Calibre | Kavita | Crimson target |
|---|---|---|---|---|---|---|---|
| EPUB | ● | ● | ● | ● | ● | ● | ● |
| PDF | ● | ● | ● (+reflow) | ● Pro | ● | ● | ● |
| MOBI/AZW(3) | ● | ● | ● | ● | ● | ○ | ◐ via Foliate mobi.js |
| KEPUB | ? | ● | ○ | ○ | ◐ | kepubify | ◐ |
| FB2 | ? | ● | ● | ● | ● | ○ | ● foliate fb2.js |
| CBZ/CBR/CB7 | ● | ● | ● | ● | ● | ● | ● foliate comic-book.js |
| DJVU | ? | ● | ● | ● | ◐ | ○ | ○ (note gap) |
| DOCX/RTF/TXT/HTML/MD | ? | ○ | ● | ● | ● | ○ | ◐ convert-on-import |
| Audiobook m4b/mp3/m4a/flac/opus | TTS only | ● (priority list) | ● mp3/m4b | TTS | ○ | ○ | ● native player |
| DRM (Adobe/LCP) | rejected [DOC] | ○ | ● | ○ | ◐ plugins | ○ | ○ (document, don't strip) |

Crimson target column = BookOrbit's `DEFAULT_FORMAT_PRIORITY` adopted verbatim, plus DOCX/RTF/TXT normalised to EPUB at import (Calibre pattern, server/desktop-side).
