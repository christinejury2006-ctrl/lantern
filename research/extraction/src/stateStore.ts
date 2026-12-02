/** Versioned reading state: progress/bookmarks/annotations with tombstones and
 *  last-write-wins merge — the sync core behind Lore/Kavita-style restore. */
export interface StateRecord<T = unknown> { key: string; value: T | null; updatedAt: number; deviceId: string; deleted?: boolean }
export class StateStore {
  private records = new Map<string, StateRecord>();
  constructor(private deviceId: string, private now: () => number = Date.now) {}
  set<T>(key: string, value: T): void { this.records.set(key, { key, value, updatedAt: this.now(), deviceId: this.deviceId }); }
  delete(key: string): void { this.records.set(key, { key, value: null, updatedAt: this.now(), deviceId: this.deviceId, deleted: true }); }
  get<T>(key: string): T | undefined { const r = this.records.get(key); return r && !r.deleted ? (r.value as T) : undefined; }
  snapshot(): StateRecord[] { return [...this.records.values()]; }
  /** Merge a snapshot from another device; newer wins, ties broken by deviceId for determinism. */
  merge(incoming: readonly StateRecord[]): number {
    let changed = 0;
    for (const r of incoming) {
      const cur = this.records.get(r.key);
      if (!cur || r.updatedAt > cur.updatedAt || (r.updatedAt === cur.updatedAt && r.deviceId > cur.deviceId)) { this.records.set(r.key, r); changed++; }
    }
    return changed;
  }
  restore(snapshot: readonly StateRecord[]): void { this.records = new Map(snapshot.map((r) => [r.key, r])); }
}
export const progressKey = (bookId: string) => `progress:${bookId}`;
export const bookmarkKey = (bookId: string, anchor: string) => `bookmark:${bookId}:${anchor}`;
