package com.crimsonlibrary.app

import android.app.Instrumentation
import android.os.SystemClock
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.readium.r2.navigator.epub.EpubNavigatorFragment

/** Observe the rendered WebView without scrolling it; a found but off-screen quote is a failure. */
object ReadiumTestProbe {
    fun waitForQuote(instrumentation: Instrumentation, quote: String, selector: String): Boolean {
        val script = """
            (function() {
                const quote = ${JSONObject.quote(quote)};
                const scope = document.querySelector(${JSONObject.quote(selector)});
                if (!scope) return false;
                const walker = document.createTreeWalker(scope, NodeFilter.SHOW_TEXT);
                let n;
                while ((n = walker.nextNode())) {
                    let offset = n.data.indexOf(quote);
                    while (offset >= 0) {
                        const r = document.createRange(); r.setStart(n, offset); r.setEnd(n, offset + quote.length);
                        const b = r.getBoundingClientRect();
                        if (b.bottom > 0 && b.top < innerHeight && b.right > 0 && b.left < innerWidth) return true;
                        offset = n.data.indexOf(quote, offset + 1);
                    }
                }
                return false;
            })()
        """.trimIndent()
        return waitForScript(instrumentation, script)
    }

    fun waitForScript(instrumentation: Instrumentation, script: String, timeoutMs: Long = 30000): Boolean {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        do {
            var activity: ReadiumReaderActivity? = null
            instrumentation.runOnMainSync {
                activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                    .filterIsInstance<ReadiumReaderActivity>().firstOrNull()
            }
            val fragment = activity?.supportFragmentManager?.findFragmentByTag("epub") as? EpubNavigatorFragment
            if (fragment != null) {
                val result = runBlocking { withContext(Dispatchers.Main) { fragment.evaluateJavascript(script) } }
                if (result == "true") return true
            }
            SystemClock.sleep(250)
        } while (SystemClock.uptimeMillis() < deadline)
        return false
    }


    /** Wait for the same Readium selection API used by the production highlight action. */
    @OptIn(org.readium.r2.shared.ExperimentalReadiumApi::class)
    fun waitForSelection(instrumentation: Instrumentation, quote: String, timeoutMs: Long = 10000): Boolean {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        do {
            var fragment: EpubNavigatorFragment? = null
            instrumentation.runOnMainSync {
                fragment = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                    .filterIsInstance<ReadiumReaderActivity>().firstOrNull()
                    ?.supportFragmentManager?.findFragmentByTag("epub") as? EpubNavigatorFragment
            }
            val selectedQuote = fragment?.let { current ->
                runBlocking { withContext(Dispatchers.Main) { current.currentSelection()?.locator?.text?.highlight } }
            }
            if (!selectedQuote.isNullOrBlank() && (quote.isBlank() || selectedQuote.contains(quote, ignoreCase = true))) return true
            SystemClock.sleep(250)
        } while (SystemClock.uptimeMillis() < deadline)
        return false
    }
}
