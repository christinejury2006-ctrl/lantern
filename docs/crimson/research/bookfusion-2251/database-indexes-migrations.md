# Database indexes, DAOs and migrations

Evidence: alternate JADX `com/bookfusion/reader/data/local/AppDatabase_Impl.java` and `o/zzia.java`/`o/zzaeh.java`. Generated database open-helper version is 110; builder names the database `bookfusion_reader.db` and supplies migration array. **High** for these visible facts, not migration correctness or data safety.

## Indexes

Generated schema declarations; SQLite permits multiple NULLs in unique indexes, so no stronger deduplication guarantee is implied. **High confidence**.

| Table | Index | Unique | Columns |
|---|---|---|---|
| `user_settings` | `index_user_settings_userId` | yes | userId |
| `books` | `index_books_userId_bookId` | no | userId, bookId |
| `books` | `index_books_path` | yes | path |
| `books` | `index_books_externalId` | no | externalId |
| `books` | `index_books_userId_syncStatus_bookId` | no | userId, syncStatus, bookId |
| `books` | `index_books_userId_bookStatus` | no | userId, bookStatus |
| `books_positions` | `index_books_positions_syncStatus` | no | syncStatus |
| `book_settings` | `index_book_settings_bookId` | yes | bookId |
| `book_font` | `index_book_font_userId` | no | userId |
| `book_font` | `index_book_font_userId_fontFamily_style` | yes | userId, fontFamily, style |
| `books_highlights` | `index_books_highlights_userId_bookId` | no | userId, bookId |
| `books_highlights` | `index_books_highlights_bookId_chapterIndex_startOffset_endOffset_startX_endX_startY_endY` | yes | bookId, chapterIndex, startOffset, endOffset, startX, endX, startY, endY |
| `books_highlights` | `index_books_highlights_userId_syncStatus_highlightId` | no | userId, syncStatus, highlightId |
| `books_highlights` | `index_books_highlights_externalId` | no | externalId |
| `books_highlights_deleted` | `index_books_highlights_deleted_bookId` | no | bookId |
| `book_highlights_colors` | `index_book_highlights_colors_userId_color` | yes | userId, color |
| `books_highlights_tags` | `index_books_highlights_tags_bookHighlightTagId_userId` | no | bookHighlightTagId, userId |
| `books_highlights_tags` | `index_books_highlights_tags_name` | yes | name |
| `books_bookmarks` | `index_books_bookmarks_bookId_userId_chapterIndex_positionInChapter` | yes | bookId, userId, chapterIndex, positionInChapter |
| `books_bookmarks` | `index_books_bookmarks_userId_syncStatus_bookmarkId` | no | userId, syncStatus, bookmarkId |
| `reading_time_tracker` | `index_reading_time_tracker_userId` | no | userId |
| `reading_time_tracker` | `index_reading_time_tracker_bookId` | no | bookId |
| `reading_time_summary` | `index_reading_time_summary_userId` | no | userId |
| `reading_time_summary` | `index_reading_time_summary_bookId` | no | bookId |
| `books_authors` | `index_books_authors_userId_name` | yes | userId, name |
| `books_authors_ref` | `index_books_authors_ref_bookId` | no | bookId |
| `books_authors_ref` | `index_books_authors_ref_bookAuthorId` | no | bookAuthorId |
| `bookshelves` | `index_bookshelves_userId_bookshelfId` | no | userId, bookshelfId |
| `bookshelves_books` | `index_bookshelves_books_bookshelfId` | no | bookshelfId |
| `bookshelves_books` | `index_bookshelves_books_bookId` | no | bookId |
| `series` | `index_series_userId_seriesId` | no | userId, seriesId |
| `series_books` | `index_series_books_seriesId` | no | seriesId |
| `series_books` | `index_series_books_bookId` | no | bookId |
| `readers` | `index_readers_userId_type` | yes | userId, type |
| `reader_settings` | `index_reader_settings_userId` | no | userId |
| `web_snapshot_resources` | `index_web_snapshot_resources_digest` | no | digest |

## Migration declarations

Below are migration classes referenced by `o/zzaeh.java`; constructor versions and SQL operation targets are recovered by simple static pattern matching, not a semantic proof of successful end-to-end upgrade. Cases where labels or methods are obfuscated are marked unknown. Changes are descriptive metadata, not copied source. **Medium** confidence for registration and recognized operations.

| Source class | Start → end | Detected operations/targets |
|---|---|---|
| `o/zzabi.java` | 18 → 19 | ALTER TABLE books_positions |
| `o/zzabo.java` | 19 → 20 | ALTER TABLE books |
| `o/zzabp.java` | 20 → 21 | ALTER TABLE books |
| `o/zzabr.java` | 21 → 22 | CREATE TABLE bookshelves, CREATE TABLE bookshelves_books |
| `o/zzabq.java` | 22 → 23 | ALTER TABLE bookshelves_books, ALTER TABLE books |
| `o/zzabn.java` | 23 → 24 | CREATE TABLE books_new, CREATE INDEX index_books_userId_bookId, INSERT INTO books_new, DROP TABLE books, DROP TABLE users_books, ALTER TABLE books_new, DROP TABLE bookshelves, CREATE TABLE bookshelves, CREATE INDEX index_bookshelves_userId_bookshelfId |
| `o/zzabw.java` | 24 → 25 | ALTER TABLE books |
| `o/zzabu.java` | 25 → 26 | ALTER TABLE books |
| `o/zzabv.java` | 26 → 27 | CREATE TABLE books_bookmarks_new, INSERT INTO books_bookmarks_new, DROP TABLE books_bookmarks, ALTER TABLE books_bookmarks_new, CREATE INDEX index_books_bookmarks_userId_bookId, CREATE TABLE books_highlights_new, INSERT INTO books_highlights_new, DROP TABLE books_highlights, ALTER TABLE books_highlights_new, CREATE INDEX index_books_highlights_userId_bookId, CREATE TABLE books_positions_new |
| `o/zzabt.java` | 27 → 28 | ALTER TABLE books |
| `o/zzabs.java` | 28 → 29 | ALTER TABLE books |
| `o/zzaca.java` | 29 → 30 | ALTER TABLE books |
| `o/zzabz.java` | 30 → 31 | ALTER TABLE users |
| `o/zzaby.java` | 31 → 32 | CREATE TABLE book_categories, CREATE INDEX index_book_categories_categoryId_userId, CREATE TABLE book_tags, CREATE INDEX index_book_tags_bookTagId_userId, CREATE TABLE book_authors, CREATE INDEX index_book_authors_bookAuthorId_userId |
| `o/zzacb.java` | 32 → 33 | ALTER TABLE books_positions |
| `o/zzabx.java` | 33 → 34 | ALTER TABLE books_highlights |
| `o/zzacd.java` | 34 → 35 | ALTER TABLE users_settings, ALTER TABLE books |
| `o/zzacg.java` | 35 → 36 | CREATE TABLE users_new, INSERT INTO users_new, DROP TABLE users, ALTER TABLE users_new |
| `o/zzacf.java` | 36 → 37 | ALTER TABLE users |
| `o/zzace.java` | 37 → 38 | ALTER TABLE books |
| `o/zzacc.java` | 38 → 39 | CREATE TABLE users_settings_new, INSERT INTO users_settings_new, DROP TABLE users_settings, ALTER TABLE users_settings_new, CREATE INDEX index_users_settings_bookFontId, CREATE INDEX index_users_settings_userId |
| `o/zzach.java` | 39 → 40 | ALTER TABLE books |
| `o/zzack.java` | 40 → 41 | ALTER TABLE books_highlights |
| `o/zzack1.java` | 41 → 42 | ALTER TABLE books_highlights |
| `o/zzaci.java` | 42 → 43 | ALTER TABLE books_highlights |
| `o/zzacj.java` | 43 → 44 | CREATE TABLE book_highlights_colors, CREATE INDEX index_book_highlights_colors_highlightColorId_userId |
| `o/zzacm.java` | 44 → 45 | CREATE TABLE books_highlights_tags, CREATE INDEX index_books_highlights_tags_bookHighlightTagId_userId, ALTER TABLE books_highlights |
| `o/zzackzza.java` | 45 → 46 | ALTER TABLE users_settings |
| `o/zzacn.java` | 46 → 47 | ALTER TABLE books_highlights |
| `o/zzacl.java` | 47 → 48 | DROP TABLE book_authors, CREATE TABLE books_authors, CREATE INDEX index_books_authors_userId, CREATE TABLE books_authors_ref, CREATE INDEX index_books_authors_ref_bookAuthorId, CREATE INDEX index_books_authors_ref_bookId |
| `o/zzaco.java` | 48 → 49 | ALTER TABLE users_settings |
| `o/zzacp.java` | 49 → 50 | ALTER TABLE books |
| `o/zzacq.java` | 50 → 51 | CREATE TABLE series, CREATE INDEX index_series_userId_seriesId, CREATE TABLE series_books, CREATE INDEX index_series_books_bookId, CREATE INDEX index_series_books_seriesId |
| `o/zzacs.java` | 51 → 52 | ALTER TABLE users_settings, ALTER TABLE series |
| `o/zzact.java` | 52 → 53 | ALTER TABLE series_books |
| `o/zzacr.java` | 53 → 54 | ALTER TABLE users, ALTER TABLE users_settings |
| `o/zzacw.java` | 54 → 55 | ALTER TABLE books_highlights |
| `o/zzacx.java` | 55 → 56 | ALTER TABLE users_settings |
| `o/zzacy.java` | 56 → 57 | ALTER TABLE users_settings |
| `o/zzacu.java` | 57 → 58 | ALTER TABLE books |
| `o/zzacv.java` | 58 → 59 | UPDATE books_settings |
| `o/zzada.java` | 59 → 60 | ALTER TABLE books |
| `o/zzadc.java` | 60 → 61 | ALTER TABLE books_highlights |
| `o/zzadd.java` | 61 → 62 | CREATE TABLE books_highlights_new, INSERT INTO books_highlights_new, DROP TABLE books_highlights, ALTER TABLE books_highlights_new, CREATE INDEX index_books_highlights_userId_bookId, UPDATE books_highlights |
| `o/zzadb.java` | 62 → 63 | ALTER TABLE users_settings |
| `o/zzacz.java` | 63 → 64 | ALTER TABLE users_settings |
| `o/zzadg.java` | 64 → 65 | ALTER TABLE users_settings |
| `o/zzadf.java` | 65 → 66 | not recovered |
| `o/zzadh.java` | 66 → 67 | ALTER TABLE books_positions |
| `o/zzade.java` | 67 → 68 | ALTER TABLE books_positions |
| `o/zzadi.java` | 68 → 69 | ALTER TABLE users_settings |
| `o/zzadj.java` | 69 → 70 | ALTER TABLE users_settings |
| `o/zzadk.java` | 70 → 71 | ALTER TABLE users_settings |
| `o/zzadn.java` | 71 → 72 | ALTER TABLE books_fonts |
| `o/zzadm.java` | 72 → 73 | ALTER TABLE users_settings |
| `o/zzadl.java` | 73 → 74 | ALTER TABLE users_settings |
| `o/zzadp.java` | 74 → 75 | ALTER TABLE books |
| `o/zzads.java` | 75 → 76 | ALTER TABLE bookshelves |
| `o/zzadq.java` | 76 → 77 | ALTER TABLE books_highlights |
| `o/zzadr.java` | 77 → 78 | ALTER TABLE users_settings |
| `o/zzado.java` | 78 → 79 | CREATE TABLE books_settings_new, INSERT INTO books_settings_new, DROP TABLE books_settings, ALTER TABLE books_settings_new, CREATE TABLE books_positions_new, INSERT INTO books_positions_new, DROP TABLE books_positions, ALTER TABLE books_positions_new |
| `o/zzadx.java` | 79 → 80 | ALTER TABLE books_positions |
| `o/zzadu.java` | 80 → 81 | ALTER TABLE users_settings |
| `o/zzadv.java` | 81 → 82 | CREATE TABLE book_settings, DROP TABLE books_settings, ALTER TABLE books_fonts, CREATE TABLE book_font, CREATE INDEX index_book_font_userId, INSERT INTO book_font, UPDATE users_settings, DROP TABLE books_fonts_old, UPDATE books, UPDATE books_bookmarks, UPDATE books_highlights |
| `o/zzadt.java` | 82 → 83 | ALTER TABLE reader_settings, CREATE TABLE book_font_new, INSERT INTO book_font_new, DROP TABLE book_font, ALTER TABLE book_font_new, CREATE INDEX index_book_font_userId |
| `o/zzadw.java` | 83 → 84 | ALTER TABLE books |
| `o/zzaeb.java` | 84 → 85 | ALTER TABLE books |
| `o/zzaea.java` | 85 → 86 | ALTER TABLE books |
| `o/zzadz.java` | 86 → 87 | CREATE TABLE reader_settings_new, INSERT INTO reader_settings_new, DROP TABLE reader_settings, ALTER TABLE reader_settings_new, CREATE INDEX index_reader_settings_userId, DROP INDEX index_book_font_userId, DROP INDEX index_book_font_userId_fontFamily_style, DROP TABLE book_font, CREATE TABLE book_font, CREATE INDEX index_book_font_userId |
| `o/zzcH.java` | 87 → 88 | UPDATE user_settings |
| `o/zzady.java` | 88 → 89 | CREATE TABLE book_highlights_colors_new, INSERT INTO book_highlights_colors_new, DROP TABLE book_highlights_colors, ALTER TABLE book_highlights_colors_new |
| `o/zzaJ.java` | 89 → 90 | DROP TABLE book_categories, DROP TABLE book_tags |
| `o/zzaI.java` | 90 → 91 | ALTER TABLE books |
| `o/zzaH.java` | 91 → 92 | CREATE TABLE book_highlights_colors_new, INSERT INTO book_highlights_colors_new, DROP TABLE book_highlights_colors, ALTER TABLE book_highlights_colors_new |
| `o/zzaG.java` | 92 → 93 | not recovered |
| `o/zzaK.java` | 93 → 94 | CREATE TABLE books_new, INSERT INTO books_new, UPDATE books_new, DROP TABLE books, ALTER TABLE books_new, CREATE INDEX index_books_userId_bookId |
| `o/zzcN.java` | 94 → 95 | CREATE TABLE reading_time_tracker, CREATE INDEX index_reading_time_tracker_userId, CREATE INDEX index_reading_time_tracker_bookId, CREATE TABLE reading_time_summary, CREATE INDEX index_reading_time_summary_userId, CREATE INDEX index_reading_time_summary_bookId, DROP TABLE books_reading_times, INSERT INTO reading_time_tracker |
| `o/zzaec.java` | 95 → 96 | ALTER TABLE reader_settings |
| `o/zzaL.java` | 96 → 97 | ALTER TABLE books_highlights |
| `o/zzbZ.java` | 97 → 98 | CREATE INDEX index_books_externalId, CREATE INDEX index_books_userId_syncStatus_bookId, CREATE INDEX index_books_userId_bookStatus, CREATE INDEX index_books_positions_syncStatus, CREATE INDEX index_books_highlights_userId_syncStatus_highlightId, CREATE INDEX index_books_bookmarks_userId_syncStatus_bookmarkId |
| `o/zzaed.java` | 98 → 99 | UPDATE books |
| `o/zzaef.java` | 99 → 100 | ALTER TABLE reader_settings |
| `o/zzabd.java` | 104 → 105 | ALTER TABLE user_settings |
| `o/zzabe.java` | 105 → 106 | ALTER TABLE books, CREATE TABLE web_snapshots, CREATE TABLE web_snapshot_resources, CREATE INDEX index_web_snapshot_resources_digest |
| `o/zzabh.java` | 106 → 107 | CREATE TABLE book_uploads, CREATE TABLE book_redirects, INSERT INTO sqlite_sequence, UPDATE sqlite_sequence, INSERT INTO book_uploads, CREATE TABLE books_new, INSERT INTO books_new, DROP TABLE books, ALTER TABLE books_new, CREATE INDEX index_books_userId_bookId, CREATE INDEX index_books_externalId |
| `o/zzabj.java` | 107 → 108 | CREATE TABLE web_snapshot_downloads |
| `o/zzabl.java` | 108 → 109 | ALTER TABLE user_settings, CREATE TABLE web_snapshot_downloads |
| `o/zzabm.java` | 109 → 110 | ALTER TABLE user_settings, CREATE TABLE books_highlights_sync, CREATE TABLE books_highlights_deleted, CREATE INDEX index_books_highlights_deleted_bookId, ALTER TABLE books_highlights, CREATE INDEX index_books_highlights_externalId, UPDATE books_highlights, DROP INDEX index_books_highlights_chapterIndex_startOffset_endOffset_startX_endX_startY_endY |
| `o/zzaay.java` | 100 → 101 | ALTER TABLE user_settings |
| `o/zzaaz.java` | 101 → 102 | ALTER TABLE books_bookmarks |
| `o/zzabf.java` | 103 → 104 | ALTER TABLE books, ALTER TABLE bookshelves, CREATE TABLE smart_query_context |
| `o/zzabg.java` | 102 → 103 | ALTER TABLE user_settings |

Version pairs not recognized by this scan are not evidence of absent migrations. Registration array count, individual constructor resolution, migration coverage, destructive fallback flags and resulting contents must be checked by bytecode or controlled migration tests before any compatibility conclusion.

Versions 100–104 were resolved separately from JADX-substituted constants in `okhttp3/internal/http/HttpStatusCodesKt.java` (101 and 103), not inferred from ordering.
