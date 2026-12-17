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

Use the Google Books API as the metadata and discovery source. The API exposes public volume search and retrieval, and Google's Books API documentation describes a personalized Books For You bookshelf populated with volume recommendations when recommendations are available. The authenticated Books API exposes `GET /volumes/recommended` for account-specific recommendations and `POST /volumes/recommended/rate` for `HAVE_IT` and `NOT_INTERESTED` feedback. Both require the `https://www.googleapis.com/auth/books` scope.

Implementation should verify the supported recommendation endpoint and authorization requirements before depending on it. If personalized recommendations are unavailable for the account or API configuration, use the user's chosen subjects/genres to query public volume search and label those results as subject-based discoveries rather than pretending they are personalized recommendations.

For public search, request only the metadata needed for cards and detail pages. For personalized recommendations, pass the `en_NG` locale to Google's recommendation endpoint and preserve Google Books volume IDs, preview/info links, thumbnail URLs, categories, language, publication date, identifiers and the API's recommendation explanation where supplied. Do not claim that Google Books offers a downloadable EPUB/PDF unless its access metadata explicitly says so. A preview link is not a download entitlement.

## Implementation status

- A public Google Books volumes client exists in `com.crimsonlibrary.app.discovery.GoogleBooksClient`.
- It supports free-text search and subject-based discovery, requests English-language results by default, deduplicates results across selected subjects, and extracts volume IDs, title, authors, description, categories, publication date, language, cover thumbnail, preview/info links, page count and ebook flag.
- The client runs network work on the IO dispatcher, applies connection/read timeouts, and sends distinct subject queries serially with 750 ms spacing. A query wave stops after an HTTP 4xx; successful results gathered before a failure remain available. Each query is limited to 20 results per page; Reading Nook rotates through pages and alternates relevance/newest ordering. Results are interleaved across selected subjects so the first genre cannot monopolize the visible shelf.
- Optional project API key: `-PcrimsonGoogleBooksApiKey=…` or `CRIMSON_GOOGLE_BOOKS_API_KEY` is compiled into `BuildConfig.GOOGLE_BOOKS_API_KEY` and appended to Books requests. It is not required to build or sign the release; absent a key, public search is sent without one. A key changes quota attribution but does not guarantee relief from a project quota, an invalid restriction, or burst/rate limits. The earlier per-IP explanation for HTTP 429 was a hypothesis, not a live-confirmed cause. The key is never committed.
- The client exposes HTTP status, Google's stable error reason, bounded `Retry-After`, and whether the request sent an optional key or Books OAuth token; it never retains the response body or prints the key. Network/5xx failures use bounded retries. A 429 is retried at most once, only when Google supplied a short explicit `Retry-After`; otherwise it is surfaced and the remaining query wave stops. See [`reading-nook-diagnosis-2026-12-11.md`](reading-nook-diagnosis-2026-12-11.md) for the unverified historical hypothesis and current live-test limits.
- Reading Nook presents 12 visible cards from a larger ranked candidate pool of up to 48. Save and Not interested actions immediately refill from that pool; a new paged request is made only when fewer than 12 eligible candidates remain. A manual Refresh picks action advances the page.
- Saved and not-interested IDs and their work metadata persist locally, so alternate Google volume IDs for the same ISBN or title/author are also excluded. Subject edits no longer clear not-interested history. Overlapping refreshes are cancelled and stale responses are prevented from replacing newer results.
- Recommendation metadata, including ratings and ISBN identifiers, is cached locally with its subject key and refresh timestamp. A matching cache remains usable offline and is refreshed after 24 hours. A failed request never overwrites a good cache with an empty result.
- The active ranking engine is adapted from Lore's Reading Nook: it mixes relevant core, popular, recent and discovery lanes, limits repeated authors, deprioritizes recently visible IDs during refresh, and deduplicates by volume ID, ISBN, or normalized title/author. A 48-candidate ranked pool sits behind the 12 visible cards.
- Active, archived and trashed Crimson catalogue entries are passed into discovery exclusion. Matching ISBNs and title/author identities are excluded so alternate Google volume IDs do not re-recommend an owned work.
- It does not require Drive authorization and does not upload private library data.
- The dialog now supports an explicit, optional Google Books connection. It requests only the Google Books OAuth scope when the user taps Connect Google Books; the access token is held in activity state for the current session and is not written to preferences or the Crimson database. The optional public-search API key is not required to build or sign a release; OAuth signing configuration is a separate requirement.
- A non-OK authorization result is no longer reported as a user cancellation. The app re-checks whether the scope is already granted and reports the Play services status code (for example `DEVELOPER_ERROR` when the OAuth client does not match the app's signing certificate). Logs use the `CrimsonGoogleAuth` tag.
- When connected, the client calls Google's authenticated `volumes/recommended.list` endpoint using locale `en_NG`, then supplements a short personalized response with subject-based results to help fill the 12-card shelf. Cards can display Google's recommendation explanation when supplied.
- Save adds a title to Crimson's wishlist and deliberately does not send `HAVE_IT`: saving a book is not proof of ownership. The separate **I own this** action stores an edition-aware owned-work identity and sends Google's `HAVE_IT` signal. **Not interested** stores a dismissed-work identity and sends `NOT_INTERESTED`. Feedback is best-effort: local state is not rolled back if Google's service is unavailable.
- Without an explicit Google Books connection, Reading Nook continues to use public subject-based search. It does not require Drive authorization.
- A Room-backed `recommendation_decisions` table stores the Google volume ID, normalized work key, title, author, decision (`SAVED`, `OWNED` or `DISMISSED`), update timestamp and the serialized Google Books card metadata. Database schema version 11 introduced the table; version 12 adds the nullable metadata JSON column so existing v11 rows remain migratable. The Reading Nook dialog observes and writes Room, imports legacy SharedPreferences decisions on first use, and restores full saved-card metadata from Room after local preference cache loss. Legacy migration journeys now include the v11-to-v12 step. The Drive manifest does not yet include recommendation decisions, so cross-device continuity is not complete.

## Data and privacy

- Store the Google Books volume ID as the external recommendation identity.
- Store local user actions and the serialized recommendation-card metadata in Crimson's Room `recommendation_decisions` table. Legacy SharedPreferences decisions are imported on first Reading Nook use. Cloud manifest synchronization is a separate pending step.
- Keep genre preferences and local action history on this device initially; synchronize them only through a future explicit library backup/catalogue sync feature.
- Do not require Google Drive authorization merely to browse public Google Books results.
- Never upload the user's private library contents to Google Books to generate recommendations.
- Do not infer sensitive personal traits from reading history. Recommendations should be explainable through selected subjects and ordinary book metadata.

## Acceptance criteria

- The first discovery visit can present 12 cards when at least 12 eligible results exist.
- Saving or marking a card Not interested replenishes the visible set from the candidate pool when another eligible result exists.
- Genre preferences can be edited and affect subject-based discovery.
- Existing active, archived and trashed library works, saved recommendations and not-interested recommendations do not reappear as fresh recommendations, including when Google assigns another volume ID to the same work.
- Offline mode shows cached cards or a clear offline state without breaking the library.
- A recommendation can be saved without downloading a payload or exceeding the 200 MiB local payload budget.
- Preview and purchase availability are accurately labelled; no unsupported download promise is made.