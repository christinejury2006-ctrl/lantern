# Crimson Google Books discovery and recommendations

## Product requirement

Crimson must retain a Google Books-powered discovery area. This is separate from the user's private library and from Google Drive backup. Recommendations must never be silently imported into the user's collection.

## First-run and ongoing behavior

- On the first opening of the discovery area, show 12 recommendations when at least 12 eligible results are available.
- Keep a larger candidate pool behind the 12 visible cards. Saving or marking a title as not interested removes it from the candidate pool and immediately promotes the next eligible result. Fetch again only when the pool cannot fill all 12 slots.
- Persist saved and not-interested volume IDs. Editing subjects must not silently erase previous not-interested decisions.
- Include editable genre/subject preferences. Use them to guide discovery, without treating a single genre selection as a permanent restriction.
- Keep recommendation cards visually distinct from the main library: use the Reading Nook floating-card treatment, book-cover-forward presentation, and clear title/author metadata.
- Provide actions to open Google Books details/preview, save a recommendation to a Crimson wishlist, and dismiss/not-interested. Saving to a wishlist must not download the book or consume the device payload budget.
- Deduplicate recommendations against active, archived and trashed library entries, plus already dismissed or saved recommendation IDs.
- Cache recommendation metadata and covers in a bounded, regenerable cache. Discovery must fail gracefully offline and must never block the private library shelf from opening.

## Google Books integration

Use the Google Books API as the metadata and discovery source. The API exposes public volume search and retrieval, and Google's Books API documentation describes a personalized Books For You bookshelf populated with volume recommendations when recommendations are available. The generated client reference also documents a volumes.recommended.list operation and a rate operation supporting dismissal signals such as HAVE_IT and NOT_INTERESTED.

Implementation should verify the supported recommendation endpoint and authorization requirements before depending on it. If personalized recommendations are unavailable for the account or API configuration, use the user's chosen subjects/genres to query public volume search and label those results as subject-based discoveries rather than pretending they are personalized recommendations.

For public search, request only the metadata needed for cards and detail pages, use the en_NG locale where supported, and preserve Google Books volume IDs, preview/info links, thumbnail URLs, categories, language, publication date and identifiers. Do not claim that Google Books offers a downloadable EPUB/PDF unless its access metadata explicitly says so. A preview link is not a download entitlement.

## Implementation status

- A public Google Books volumes client exists in `com.crimsonlibrary.app.discovery.GoogleBooksClient`.
- It supports free-text search and subject-based discovery, requests English-language results by default, deduplicates results across selected subjects, and extracts volume IDs, title, authors, description, categories, publication date, language, cover thumbnail, preview/info links, page count and ebook flag.
- The client runs network work on the IO dispatcher, applies connection/read timeouts, limits each subject query to 40 results, and reports HTTP/network failures without crashing the library. Results are interleaved across selected subjects so the first genre cannot monopolize the visible shelf; duplicate volume IDs are removed while preserving first-seen order.
- Reading Nook presents 12 visible cards from a larger fetched candidate pool. Save and Not interested actions immediately refill from that pool; a new request is made only when fewer than 12 eligible candidates remain.
- Saved and not-interested IDs persist locally. Subject edits no longer clear not-interested history. Overlapping refreshes are cancelled and stale responses are prevented from replacing newer results.
- Recommendation metadata is cached locally and filtered again against current owned, saved and not-interested state when used offline.
- It does not require Drive authorization and does not upload private library data.
- The feed is subject-based public Google Books discovery, not yet the authenticated personalized Books For You bookshelf.

## Data and privacy

- Store the Google Books volume ID as the external recommendation identity.
- Store local user actions (saved, dismissed, not interested) in Crimson's own catalogue database.
- Keep genre preferences local initially; synchronize them only through a future explicit library backup/catalogue sync feature.
- Do not require Google Drive authorization merely to browse public Google Books results.
- Never upload the user's private library contents to Google Books to generate recommendations.
- Do not infer sensitive personal traits from reading history. Recommendations should be explainable through selected subjects and ordinary book metadata.

## Acceptance criteria

- The first discovery visit can present 12 cards when at least 12 eligible results exist.
- Saving or marking a card Not interested replenishes the visible set from the candidate pool when another eligible result exists.
- Genre preferences can be edited and affect subject-based discovery.
- Existing library items and dismissed titles do not reappear as fresh recommendations.
- Offline mode shows cached cards or a clear offline state without breaking the library.
- A recommendation can be saved without downloading a payload or exceeding the 200 MiB local payload budget.
- Preview and purchase availability are accurately labelled; no unsupported download promise is made.