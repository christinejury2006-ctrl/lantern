/** Cover-grid windowing (virtualisation math) + shelf sorting. No rendering code. */
export interface GridWindow { start: number; end: number; rowStart: number; rowEnd: number }
export function gridWindow(itemCount: number, columns: number, rowHeight: number, scrollY: number, viewportHeight: number, overscanRows = 2): GridWindow {
  const rows = Math.ceil(itemCount / columns);
  const rowStart = Math.max(0, Math.floor(scrollY / rowHeight) - overscanRows);
  const rowEnd = Math.min(rows, Math.ceil((scrollY + viewportHeight) / rowHeight) + overscanRows);
  return { rowStart, rowEnd, start: rowStart * columns, end: Math.min(itemCount, rowEnd * columns) };
}
export interface ShelfItem { title: string; author: string; progress?: number; addedAt: number }
export const byTitle = (a: ShelfItem, b: ShelfItem) => a.title.localeCompare(b.title);
export const byRecent = (a: ShelfItem, b: ShelfItem) => b.addedAt - a.addedAt;
export const byProgress = (a: ShelfItem, b: ShelfItem) => (b.progress ?? 0) - (a.progress ?? 0);
export function search<T extends ShelfItem>(items: readonly T[], query: string): T[] {
  const q = query.trim().toLowerCase();
  return q ? items.filter((i) => i.title.toLowerCase().includes(q) || i.author.toLowerCase().includes(q)) : [...items];
}
