package com.xpmihail.cnwidgetbridge.root

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Patches Wallet CN's lock-screen Data Usage QuickApp (`com.recharge.quickapp`)
 * so `hasCTAPermission` evaluates to true instead of showing blank gray fallback
 * rectangles on Global ROMs where CN Wallet's CTA server isn't reachable.
 */
object WalletQuickAppPatcher {

    private val SEARCH_ROOTS = listOf(
        "/data/data/com.nearme.instant.card/app_card/com.recharge.quickapp",
        "/data/user_de/0/com.android.systemui/app_card/com.recharge.quickapp",
        "/data/data/com.oplus.wallpapers/app_card/com.recharge.quickapp",
    )

    suspend fun patchDataUsageCard(): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val findCmd = SEARCH_ROOTS.joinToString(" ; ") { root ->
                "find $root -name 'index.js' 2>/dev/null"
            }
            val found = RootShell.exec(findCmd).out
                .map { it.trim() }
                .filter { it.endsWith("/index.js") }
                .distinct()

            if (found.isEmpty()) {
                error("No com.recharge.quickapp index.js found. Add the Wallet CN Data Usage widget once first.")
            }

            var patchedCount = 0
            for (path in found) {
                val backupPath = "$path.cnwb.bak"
                val cmd = """
                    if [ ! -f "$backupPath" ]; then cp -p "$path" "$backupPath"; fi
                    sed -i -E 's/hasCTAPermission=([a-zA-Z0-9_!]+)/hasCTAPermission=!0/g' "$path"
                """.trimIndent()
                val res = RootShell.exec(cmd)
                if (res.isSuccess) patchedCount++
            }

            // Clear compiled quickjs bytecode caches so the patched index.js reloads.
            val clearCmds = SEARCH_ROOTS.map { root ->
                "rm -rf $root/quickjs_* ${root.substringBeforeLast('/')}/quickjs_* 2>/dev/null || true"
            }.toTypedArray()
            RootShell.exec(*clearCmds)

            patchedCount
        }
    }
}
