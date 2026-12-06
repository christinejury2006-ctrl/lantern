# Generated Room schema inventory

Evidence: JADX 1.1.0 output `com/bookfusion/reader/data/local/AppDatabase_Impl.java` CREATE TABLE strings; high confidence for visible schema, not migration history or runtime usage. Generated names are included as factual identifiers only. Obfuscation and decompiler errors limit coverage. SQL constraints other than foreign keys are not enumerated here.

## `users`

Columns: `userId`, `externalId`, `email`, `fullName`, `analyticsId`, `timestamp`, `kindleName`, `birthDate`, `bio`, `facebookName`, `loyal`.

## `user_settings`

Columns: `userSettingsId`, `userId`, `systemThemeType`, `appThemeType`, `themeHighContrastColor`, `einkOptimizationMode`, `lastReviewPromptAt`, `booksListType`, `booksSortType`, `booksViewMode`, `bookHighlightsSortType`, `seriesSortType`, `bookshelfHighlightsSortType`, `booksRandomSeed`, `seriesRandomSeed`, `bookshelfHighlightsRandomSeed`, `volumeKeysMode`, `voices`, `dictionary`, `translate`, `readerPanelsDocked`, `readerPanelLeftWidth`, `readerPanelRightWidth`, `readerBrightness`.

Foreign keys: `userId` → `users.userId`.

## `books`

Columns: `bookId`, `userId`, `externalId`, `number`, `downloadId`, `path`, `bookType`, `contentType`, `authors`, `title`, `summary`, `language`, `coverUrl`, `permissions`, `secure`, `tags`, `categories`, `contentUnitsCount`, `bookStatus`, `lastSyncAt`, `addedAt`, `expiresAt`, `updatedAt`, `progress`, `migratedDrmFlag`, `lastReadAt`, `size`, `coverFilePath`, `digest`, `listTypes`, `enhancementType`, `source`, `syncStatus`, `publishedAt`, `publisherName`, `url`, `privacyAudience`, `privacyFriendListIds`, `originalFileContentType`, `originalFileSize`, `webSnapshotSize`, `metadataVersion`.

Foreign keys: `userId` → `users.userId`.

## `books_positions`

Columns: `bookId`, `chapterIndex`, `positionInChapter`, `updatedAt`, `percentage`, `offset`, `mediaOverlayRefId`, `cfi`, `syncStatus`.

Foreign keys: `bookId` → `books.bookId`.

## `book_settings`

Columns: `bookSettingsId`, `bookId`.

Foreign keys: `bookId` → `books.bookId`.

## `book_font`

Columns: `bookFontId`, `userId`, `fontFamily`, `style`, `filePath`, `extension`.

Foreign keys: `userId` → `users.userId`.

## `books_highlights`

Columns: `highlightId`, `userId`, `bookId`, `chapterIndex`, `quote`, `quoteHtml`, `comment`, `externalId`, `startOffset`, `endOffset`, `quotePrefix`, `quoteSuffix`, `quoteUrl`, `startX`, `endX`, `startY`, `endY`, `chapterTitle`, `chapterPath`, `positionPercentage`, `addedAt`, `updatedAt`, `shareUrl`, `color`, `tags`, `quoteImageUrl`, `quoteImageWidth`, `quoteImageHeight`, `syncStatus`, `addSentAt`.

Foreign keys: `userId` → `users.userId`; `bookId` → `books.bookId`.

## `books_highlights_sync`

Columns: `bookId`, `since`, `syncedAt`.

Foreign keys: `bookId` → `books.bookId`.

## `books_highlights_deleted`

Columns: `externalId`, `bookId`, `deletedAt`.

Foreign keys: `bookId` → `books.bookId`.

## `book_highlights_colors`

Columns: `highlightColorId`, `userId`, `color`, `usedAt`.

Foreign keys: `userId` → `users.userId`.

## `books_highlights_tags`

Columns: `bookHighlightTagId`, `userId`, `name`.

Foreign keys: `userId` → `users.userId`.

## `books_bookmarks`

Columns: `bookmarkId`, `userId`, `bookId`, `externalId`, `chapterName`, `chapterIndex`, `positionInChapter`, `syncStatus`, `cfi`.

Foreign keys: `userId` → `users.userId`; `bookId` → `books.bookId`.

## `reading_time_tracker`

Columns: `id`, `userId`, `bookId`, `duration`, `loggedAt`, `online`, `foreground`, `listening`.

Foreign keys: `userId` → `users.userId`; `bookId` → `books.bookId`.

## `reading_time_summary`

Columns: `userId`, `bookId`, `totalDuration`.

Foreign keys: `userId` → `users.userId`; `bookId` → `books.bookId`.

## `books_authors`

Columns: `bookAuthorId`, `userId`, `name`.

Foreign keys: `userId` → `users.userId`.

## `books_authors_ref`

Columns: `bookId`, `bookAuthorId`.

Foreign keys: `bookId` → `books.bookId`; `bookAuthorId` → `books_authors.bookAuthorId`.

## `bookshelves`

Columns: `bookshelfId`, `userId`, `externalId`, `name`, `creationToken`, `smart`, `syncStatus`, `smartQuery`, `groupBy`.

Foreign keys: `userId` → `users.userId`.

## `bookshelves_books`

Columns: `bookshelfId`, `bookId`, `syncStatus`.

Foreign keys: `bookshelfId` → `bookshelves.bookshelfId`; `bookId` → `books.bookId`.

## `series`

Columns: `seriesId`, `userId`, `externalId`, `title`, `creationToken`, `addedAt`, `syncStatus`.

Foreign keys: `userId` → `users.userId`.

## `series_books`

Columns: `seriesId`, `bookId`, `indexx`, `syncStatus`.

Foreign keys: `seriesId` → `series.seriesId`; `bookId` → `books.bookId`.

## `readers`

Columns: `readerId`, `userId`, `type`, `readerSettingsId`.

Foreign keys: `userId` → `users.userId`; `readerSettingsId` → `reader_settings.readerSettingsId`.

## `reader_settings`

Columns: `readerSettingsId`, `userId`, `fontFamily`, `fontStyle`, `externalId`, `name`, `viewDirection`, `viewMode`, `columnMode`, `lineHeight`, `scaleFactor`, `themeType`, `themeBackgroundColor`, `themeItemsColor`, `themeLinkColor`, `animationMode`, `verticalMargin`, `horizontalMargin`, `orientationMode`, `textAlignment`, `audioRate`, `sleepMode`, `mediaOverlayAutoplayMode`, `ttsMode`, `hyphenationMode`, `cleanModeMode`, `paragraphSpacing`, `tapZones`, `updatedAt`, `syncStatus`, `creationToken`.

Foreign keys: `userId` → `users.userId`.

## `smart_query_context`

Columns: `userId`, `friendLists`, `smartShelvesAllowed`, `familySharingAllowed`.

Foreign keys: `userId` → `users.userId`.

## `web_snapshots`

Columns: `bookId`, `version`, `entryUrl`, `pendingUpload`.

## `web_snapshot_resources`

Columns: `bookId`, `position`, `url`, `digest`, `mime`, `redirectTo`, `contentDisposition`.

Foreign keys: `bookId` → `web_snapshots.bookId`.

## `web_snapshot_downloads`

Columns: `bookId`.

## `book_uploads`

Columns: `bookId`, `creationToken`, `uploadKey`, `fileName`, `state`, `statusCode`, `statusMessage`.

Foreign keys: `bookId` → `books.bookId`.

## `book_redirects`

Columns: `fromBookId`, `toBookId`, `createdAt`.
