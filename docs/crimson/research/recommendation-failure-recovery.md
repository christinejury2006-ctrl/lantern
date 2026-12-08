# Recommendation fetch recovery

## Investigation

At `a2ff10a`, Crimson's existing genre onboarding and ranking pipeline uses parallel query waves adapted from the repository's Lore recommendation foundation. `GoogleBooksClient.searchQueries` accepted any successful query response as success, even if all successful responses were empty and another query failed. The dialog would then interpret the empty list as exhausted results and could replace a usable cache with an empty one. An empty successful query is not evidence that a failed query has no results.

## Change

The existing client now treats a mixed failure plus no returned books as an unavailable request, allowing the existing dialog error path to re-filter and show its saved cache if it matches the selected subjects. All-success empty responses remain normal exhaustion. If at least one query returns books, partial results remain available and are interleaved and deduplicated as before. Cancellation still propagates. Focused controlled-fetch tests cover failure/empty, recovery on retry, all-empty exhaustion, partial results and cancellation. They do not exercise the Compose dialog, real Google Books, a Google account or live offline behavior. In particular the existing client does not yet surface a separate partial-failure warning when some books are returned.

Wishlist exclusions are unchanged: the dialog filters cached and fetched candidates through `RecommendationEngine` with saved IDs and saved works; the wishlist is a separate destination. Further acceptance requires a controlled UI journey for cache isolation across genre changes and saved items, live-provider retry/exhaustion evidence, and current-head integrated tests. No proprietary APK code, format or service protocol is used.
