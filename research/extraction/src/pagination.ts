/** Column pagination, distilled from Foliate-js's paginator: content is laid out in
 *  fixed-width columns; a "page" is `columnsPerPage` columns. Pure offset math — no DOM. */
export interface PageMap { pageCount: number; columnWidth: number; columnsPerPage: number; totalColumns: number }
export function buildPageMap(contentWidth: number, columnWidth: number, gap = 0, columnsPerPage = 1): PageMap {
  const step = columnWidth + gap;
  const totalColumns = Math.max(1, Math.ceil(contentWidth / step));
  return { columnWidth, columnsPerPage, totalColumns, pageCount: Math.ceil(totalColumns / columnsPerPage) };
}
export function pageForOffset(offsetX: number, map: PageMap, gap = 0): number {
  const col = Math.floor(offsetX / (map.columnWidth + gap));
  return Math.min(map.pageCount - 1, Math.max(0, Math.floor(col / map.columnsPerPage)));
}
export function offsetForPage(page: number, map: PageMap, gap = 0): number {
  const p = Math.min(map.pageCount - 1, Math.max(0, page));
  return p * map.columnsPerPage * (map.columnWidth + gap);
}
/** Anchor = fractional position, stable across font-size changes (CFI's practical stand-in). */
export type Anchor = { fraction: number };
export const anchorAt = (offsetX: number, contentWidth: number): Anchor => ({ fraction: contentWidth ? offsetX / contentWidth : 0 });
export const offsetAt = (a: Anchor, contentWidth: number): number => a.fraction * contentWidth;
