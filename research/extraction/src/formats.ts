/** Format model extracted from BookOrbit's format-priority logic, rewritten dependency-free. */
export const DEFAULT_FORMAT_PRIORITY = [
  "epub", "kepub", "pdf", "cbz", "cbr", "cb7", "mobi", "azw3", "azw",
  "fb2", "djvu", "m4b", "mp3", "m4a", "opus", "ogg", "flac",
] as const;
export type BookFormat = (typeof DEFAULT_FORMAT_PRIORITY)[number];
export const READ_ALONG_KEY = "epub:readalong";

export function formatKey(format: string, readAlong = false): string {
  const f = format.toLowerCase();
  return f === "epub" && readAlong ? READ_ALONG_KEY : f;
}
export function normalizePriority(stored?: readonly string[] | null): string[] {
  const base = stored?.length ? stored.map((s) => s.toLowerCase()) : [...DEFAULT_FORMAT_PRIORITY];
  const missing = DEFAULT_FORMAT_PRIORITY.filter((f) => !base.includes(f));
  const withEpub = base.includes("epub") ? base : [...base];
  const epubAt = withEpub.indexOf("epub");
  const list = [...withEpub, ...missing];
  if (!list.includes(READ_ALONG_KEY) && epubAt >= 0) list.splice(epubAt, 0, READ_ALONG_KEY);
  return list;
}
export function rank(key: string, priority: readonly string[]): number {
  const i = priority.indexOf(key);
  return i === -1 ? Number.MAX_SAFE_INTEGER : i;
}
/** Group duplicate files of one book; best edition first per priority. */
export function bestEdition<T extends { format: string; readAlong?: boolean }>(
  editions: readonly T[], priority: readonly string[] = normalizePriority(),
): T[] {
  return [...editions].sort((a, b) =>
    rank(formatKey(a.format, a.readAlong), priority) - rank(formatKey(b.format, b.readAlong), priority));
}
