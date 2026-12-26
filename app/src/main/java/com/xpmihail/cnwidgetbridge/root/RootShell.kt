package com.xpmihail.cnwidgetbridge.root

import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object RootShell {

    val SAFE_WIDGET_APPS = listOf(
        "com.android.launcher",
        "com.coloros.assistantscreen",
        "com.nearme.instant.card",
        "com.oplus.pantanal.ums",
        "com.coloros.digitalwellbeing",
        "com.coloros.calculator",
        "com.oneplus.calculator",
    )

    suspend fun isRootGranted(): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            Shell.getShell().isRoot
        }.getOrDefault(false)
    }

    suspend fun exec(vararg commands: String): Shell.Result = withContext(Dispatchers.IO) {
        Shell.cmd(*commands).exec()
    }

    /**
     * Force-stops only safe, allowlisted widget/launcher packages.
     * Explicitly NEVER kills com.android.systemui.
     */
    suspend fun restartSafeApps(packages: Collection<String>): Boolean = withContext(Dispatchers.IO) {
        val safeTargets = packages.filter { it in SAFE_WIDGET_APPS && it != "com.android.systemui" }
        if (safeTargets.isEmpty()) return@withContext true
        val cmds = safeTargets.map { "am force-stop $it" }.toTypedArray()
        Shell.cmd(*cmds).exec().isSuccess
    }
}
