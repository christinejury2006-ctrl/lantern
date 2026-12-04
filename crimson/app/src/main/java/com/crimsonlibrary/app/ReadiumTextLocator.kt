package com.crimsonlibrary.app

import org.json.JSONObject
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.publication.Locator

/** Capture a text quote at the visible top of a reflowable resource.
 * Readium 3.0 restores its text quote + CSS selector, not domRange offsets.
 * The original engine progression is retained as fallback if the quote cannot be matched.
 */
@OptIn(ExperimentalReadiumApi::class)
internal suspend fun visibleTextLocator(nav: EpubNavigatorFragment, current: Locator): Locator? {
    val script = """
        (function() {
          if (!document.body) return null;
          function selectorFor(element) {
            const parts = [];
            while (element && element.nodeType === Node.ELEMENT_NODE) {
              if (element.id && document.querySelectorAll('#' + CSS.escape(element.id)).length === 1) {
                parts.unshift('#' + CSS.escape(element.id));
                break;
              }
              let part = element.localName;
              const siblings = element.parentElement ? Array.from(element.parentElement.children).filter(e => e.localName === element.localName) : [];
              if (siblings.length > 1) part += ':nth-of-type(' + (siblings.indexOf(element) + 1) + ')';
              parts.unshift(part);
              element = element.parentElement;
            }
            return parts.join(' > ');
          }
          const walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
          let node;
          while ((node = walker.nextNode())) {
            if (!node.data.trim() || !node.parentElement) continue;
            const style = getComputedStyle(node.parentElement);
            if (style.visibility === 'hidden' || style.display === 'none') continue;
            const all = document.createRange(); all.selectNodeContents(node);
            const bounds = all.getBoundingClientRect();
            if (bounds.bottom <= 0 || bounds.top >= innerHeight || bounds.right <= 0 || bounds.left >= innerWidth) continue;
            let lo = 0, hi = node.length - 1;
            while (lo < hi) {
              const mid = Math.floor((lo + hi) / 2);
              const r = document.createRange(); r.setStart(node, mid); r.setEnd(node, mid + 1);
              if (r.getBoundingClientRect().bottom <= 1) lo = mid + 1; else hi = mid;
            }
            while (lo < node.length - 1 && /\s/.test(node.data[lo])) lo++;
            const highlight = node.data.slice(lo, Math.min(node.length, lo + 80));
            if (!highlight.trim()) continue;
            return {selector: selectorFor(node.parentElement), highlight: highlight, before: node.data.slice(Math.max(0, lo - 80), lo), after: node.data.slice(lo + highlight.length, lo + highlight.length + 80)};
          }
          return null;
        })()
    """.trimIndent()
    val raw = nav.evaluateJavascript(script) ?: return null
    if (nav.currentLocator.value.href != current.href) return null
    val quote = runCatching { JSONObject(raw) }.getOrNull() ?: return null
    val selector = quote.optString("selector").takeIf { it.isNotBlank() } ?: return null
    val highlight = quote.optString("highlight").takeIf { it.isNotBlank() } ?: return null
    return current.copy(
        locations = current.locations.copy(otherLocations = current.locations.otherLocations + ("cssSelector" to selector)),
        text = Locator.Text(before = quote.optString("before").takeIf { it.isNotEmpty() }, highlight = highlight,
            after = quote.optString("after").takeIf { it.isNotEmpty() })
    )
}

/** Check whether an exact stored quote is currently on screen; never moves the viewport. */
@OptIn(ExperimentalReadiumApi::class)
internal suspend fun textQuoteVisible(nav: EpubNavigatorFragment, quote: String, selector: String?): Boolean {
    val script = """
        (function() {
          const quote = ${JSONObject.quote(quote)};
          const selector = ${JSONObject.quote(selector ?: "body")};
          const scope = document.querySelector(selector);
          if (!scope) return false;
          const walker = document.createTreeWalker(scope, NodeFilter.SHOW_TEXT);
          let node;
          while ((node = walker.nextNode())) {
            let offset = node.data.indexOf(quote);
            while (offset >= 0) {
              const range = document.createRange(); range.setStart(node, offset); range.setEnd(node, offset + quote.length);
              const rect = range.getBoundingClientRect();
              if (rect.bottom > 0 && rect.top < innerHeight && rect.right > 0 && rect.left < innerWidth) return true;
              offset = node.data.indexOf(quote, offset + 1);
            }
          }
          return false;
        })()
    """.trimIndent()
    return nav.evaluateJavascript(script) == "true"
}
