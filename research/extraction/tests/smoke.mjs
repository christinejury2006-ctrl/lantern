import assert from "node:assert";
import { buildPageMap, pageForOffset, offsetForPage, anchorAt, offsetAt } from "../dist/src/pagination.js";
import { StateStore, progressKey } from "../dist/src/stateStore.js";
import { gridWindow, search, byTitle } from "../dist/src/grid.js";
import { bestEdition, normalizePriority } from "../dist/src/formats.js";
const map = buildPageMap(10000, 600, 0, 2);
assert.equal(map.totalColumns, 17); assert.equal(map.pageCount, 9);
assert.equal(pageForOffset(offsetForPage(3, map), map), 3);
const a = anchorAt(2500, 10000); assert.equal(offsetAt(a, 20000), 5000); // anchor survives reflow
let t = 1000; const phone = new StateStore("phone", () => t); const tab = new StateStore("tablet", () => t);
phone.set(progressKey("b1"), { fraction: 0.4 }); t = 2000; tab.set(progressKey("b1"), { fraction: 0.9 });
tab.merge(phone.snapshot()); assert.equal(tab.get(progressKey("b1")).fraction, 0.9);
tab.delete(progressKey("b1")); phone.merge(tab.snapshot()); assert.equal(phone.get(progressKey("b1")), undefined); // tombstone wins
const w = gridWindow(1000, 3, 220, 2200, 800); assert.equal(w.start, 24); assert.ok(w.end <= 48);
assert.equal(search([{title:"Dune",author:"Herbert",addedAt:1},{title:"Emma",author:"Austen",addedAt:2}], "aus").length, 1);
assert.equal(bestEdition([{format:"mobi"},{format:"epub"}])[0].format, "epub");
assert.ok(normalizePriority().indexOf("epub:readalong") < normalizePriority().indexOf("epub"));
console.log("SMOKE OK");
