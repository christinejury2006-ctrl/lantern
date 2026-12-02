# Crimson — Competitive Teardown & Architecture Reverse-Engineering (Assignment 02)

Status: evidence-based desk research + local model experiments. No target-app binaries or accounts were used; nothing private, DRM-protected or paywalled was accessed. Every architectural claim is labelled **observed / officially documented / inferred / unknown**.

## Contents
- `teardowns/` — one report per application (BookFusion, BookOrbit, PocketBook Reader, Moon+ Reader, Calibre, Kavita) + references (Google Play Books, Lore, Trove).
- `comparisons/` — feature matrix, storage, reader, format compatibility, offline behaviour, device migration, cost & subscription.
- `experiments/` — the ten required comparative investigations, with exact conditions; experiments actually run locally are labelled **RUN (local model)**; app-behaviour experiments that could not be run honestly are labelled **NOT RUN — evidence gap** with the protocol that would run them.
- `evidence/` — source register.
- `extraction/` — clean, modular TypeScript implementation extracted from BookOrbit (Foliate-js) and Kavita (webtoon/infinite-scroll) architecture, bloat stripped (the "REA guidelines" were not defined anywhere in the repo or assignment; this extraction therefore applies the criteria the assignment itself states — core logic only, styling removed, modular TS).
- `CRIMSON_COMPETITIVE_ARCHITECTURE_BLUEPRINT.md` — final synthesis.
- `RECOMMENDATIONS_AND_BACKLOG.md` — prioritised implementation backlog.

## Concept video
The "supplied Crimson concept video" could not be located anywhere in the repository (searched for media files and references). Moon+ visual comparison is therefore documented against Moon+'s published feature/screen descriptions, and the gap is flagged in the Moon+ teardown.
