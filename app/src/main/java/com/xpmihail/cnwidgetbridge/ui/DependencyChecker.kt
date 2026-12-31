package com.xpmihail.cnwidgetbridge.ui

import android.content.Context
import android.content.pm.PackageManager
import com.xpmihail.cnwidgetbridge.BuildConfig
import com.xpmihail.cnwidgetbridge.prefs.BridgePrefs
import com.xpmihail.cnwidgetbridge.root.CatalogStatus
import com.xpmihail.cnwidgetbridge.root.UmsAssistantEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

enum class CompatTier(
    val badge: String,
    val label: String,
    val description: String,
) {
    TESTED_WORKING(
        badge = "Tested",
        label = "Tested, Working",
        description = "Tested and confirmed 100% working with CNWidgetBridge.",
    ),
    UNTESTED_HIGH(
        badge = "Likely OK",
        label = "Untested, High Probability",
        description = "Not directly tested yet, but very likely to work without issues.",
    ),
    UNTESTED_LOW(
        badge = "Low Chance",
        label = "Untested, Low Probability",
        description = "Not tested and has a lower chance of working properly. You may run into issues.",
    ),
    TESTED_NOT_WORKING(
        badge = "Broken",
        label = "Tested, Not Working",
        description = "Tested and confirmed incompatible with CNWidgetBridge.",
    ),
    UNTESTED_UNKNOWN(
        badge = "Unknown",
        label = "Untested, Unknown",
        description = "Compatibility for this version is unknown (including all 18.x versions).",
    ),
    WRONG_VARIANT(
        badge = "Shelf",
        label = "Wrong Variant",
        description = "Detected OnePlus Shelf instead of ColorOS Quick Glance CN.",
    ),
    MISSING(
        badge = "Missing",
        label = "Not Installed",
        description = "This package is not installed on your device.",
    ),
}

@Serializable
data class AppCompatRule(
    val green: List<String> = emptyList(),
    val yellow: List<String> = emptyList(),
    val orange: List<String> = emptyList(),
    val red: List<String> = emptyList(),
)

@Serializable
data class CompatMatrix(
    val rules: Map<String, AppCompatRule> = emptyMap(),
)

data class DependencyCheckResult(
    val id: String,
    val title: String,
    val packageName: String,
    val required: Boolean,
    val installedVersion: String?,
    val testedVersions: List<String>,
    val tier: CompatTier,
    val statusNote: String,
    val isIgnored: Boolean = false,
)

sealed interface UpdateCheckState {
    data object Idle : UpdateCheckState
    data object Checking : UpdateCheckState
    data object UpToDate : UpdateCheckState
    data class UpdateAvailable(val latestVersion: String, val releaseUrl: String) : UpdateCheckState
    data class Error(val message: String) : UpdateCheckState
}

data class LibraryCredit(
    val name: String,
    val artifact: String,
    val license: String,
    val url: String,
)

object DependencyChecker {

    private const val GITHUB_RELEASES_API =
        "https://api.github.com/repos/xpmihail/CNWidgetBridge/releases/latest"
    private const val GITHUB_COMPAT_JSON_URL =
        "https://raw.githubusercontent.com/xpmihail/CNWidgetBridge/main/compat.json"

    private val json = Json { ignoreUnknownKeys = true }

    val BUILTIN_MATRIX = CompatMatrix(
        rules = mapOf(
            "quick_glance" to AppCompatRule(
                green = listOf("17.1.24"),
                yellow = listOf("17.0.60", "17.0.48", "17.0.42"),
                orange = listOf("17.16.40", "17.20.6", "17.14.60", "17.14.40", "17.13.50", "17.13.40"),
                red = listOf("17.17.40"),
            ),
            "ums_global" to AppCompatRule(
                green = listOf("17.26.6", "17.30.0"),
                yellow = listOf("17.30.x", "17.28.x", "17.26.x", "17.24.x", "17.22.x"),
                orange = listOf("17.20.x", "17.18.x"),
                red = emptyList(),
            ),
            "ums_cn" to AppCompatRule(
                green = listOf("17.34.0", "17.30.5", "17.30.0"),
                yellow = listOf("17.30.x", "17.28.x", "17.26.x", "17.24.x", "17.22.x"),
                orange = listOf("17.20.x", "17.18.x"),
                red = emptyList(),
            ),
            "card_service" to AppCompatRule(
                green = listOf("11.1.1"),
                yellow = listOf("11.1.0", "11.0.18", "11.0.17"),
                orange = listOf("11.3.0", "11.1.2"),
                red = emptyList(),
            ),
            "system_launcher" to AppCompatRule(
                green = listOf("17.6.5"),
                yellow = listOf("17.6.4", "17.6.3", "17.5.5", "17.5.4"),
                orange = listOf("17.3.x"),
                red = emptyList(),
            ),
            "digital_wellbeing" to AppCompatRule(
                green = listOf("17.8.1", "17.8.0"),
                yellow = listOf("17.7.0", "17.6.5", "17.5.1"),
                orange = listOf("17.x"),
                red = emptyList(),
            ),
            "calculator" to AppCompatRule(
                green = listOf("17.4.12", "17.3.4"),
                yellow = listOf("17.4.x", "17.3.x"),
                orange = listOf("17.x"),
                red = emptyList(),
            ),
            "clock" to AppCompatRule(
                green = listOf("17.14.0", "17.14.1"),
                yellow = listOf(">=17.8.0"),
                orange = listOf("17.x"),
                red = emptyList(),
            ),
            "weather" to AppCompatRule(
                green = listOf("17.15.10", "17.15.20", "17.15.200", "17.15.30", "17.18.2"),
                yellow = listOf(">=17.9.10"),
                orange = listOf("17.x"),
                red = emptyList(),
            ),
            "wallet" to AppCompatRule(
                green = listOf("5.51.1-4", "5.43.9-1"),
                yellow = listOf("*"),
                orange = emptyList(),
                red = emptyList(),
            ),
        ),
    )

    val LIBRARIES = listOf(
        LibraryCredit(
            name = "COUI (ColorOS 17 Compose UI)",
            artifact = "io.github.suqi8.coui.kmp",
            license = "Apache-2.0",
            url = "https://github.com/suqi8/coui",
        ),
        LibraryCredit(
            name = "DexKit",
            artifact = "org.luckypray:dexkit",
            license = "LGPL-3.0",
            url = "https://github.com/LuckyPray/DexKit",
        ),
        LibraryCredit(
            name = "libsu",
            artifact = "com.github.topjohnwu.libsu",
            license = "Apache-2.0",
            url = "https://github.com/topjohnwu/libsu",
        ),
        LibraryCredit(
            name = "Xposed API",
            artifact = "de.robv.android.xposed:api",
            license = "Apache-2.0",
            url = "https://github.com/rovo89/XposedBridge",
        ),
        LibraryCredit(
            name = "Jetpack Compose & AndroidX Activity",
            artifact = "androidx.activity:activity-compose",
            license = "Apache-2.0",
            url = "https://developer.android.com/jetpack/compose",
        ),
        LibraryCredit(
            name = "Kotlinx Coroutines & Serialization",
            artifact = "org.jetbrains.kotlinx",
            license = "Apache-2.0",
            url = "https://github.com/Kotlin",
        ),
    )

    private fun overrideFile(context: Context): File = File(context.filesDir, "compat_override.json")

    private fun loadActiveMatrix(context: Context): CompatMatrix {
        val file = overrideFile(context)
        if (file.isFile) {
            runCatching {
                val remote = json.decodeFromString<CompatMatrix>(file.readText())
                if (remote.rules.isNotEmpty()) {
                    return CompatMatrix(BUILTIN_MATRIX.rules + remote.rules)
                }
            }
        }
        return BUILTIN_MATRIX
    }

    suspend fun syncRemoteCompatMatrix(context: Context): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL(GITHUB_COMPAT_JSON_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6000
                readTimeout = 6000
                setRequestProperty("User-Agent", "CNWidgetBridge/${BuildConfig.VERSION_NAME}")
            }
            try {
                if (conn.responseCode !in 200..299) return@runCatching false
                val text = conn.inputStream.bufferedReader().use { it.readText() }
                val parsed = json.decodeFromString<CompatMatrix>(text)
                if (parsed.rules.isNotEmpty()) {
                    overrideFile(context).writeText(text)
                    true
                } else {
                    false
                }
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(false)
    }

    /**
     * Evaluates a version string against an [AppCompatRule].
     * Any 18.x version is immediately sorted into [CompatTier.UNTESTED_UNKNOWN].
     */
    fun evaluateVersion(rawVersion: String, rule: AppCompatRule): CompatTier {
        val ver = normalizeVersion(rawVersion)
        // Rule: instantly sort anything 18.x into Untested, Unknown.
        val major = parseNumericParts(ver).firstOrNull()
        if (major == 18) return CompatTier.UNTESTED_UNKNOWN

        if (rule.red.any { matchesPattern(ver, it) }) return CompatTier.TESTED_NOT_WORKING
        if (rule.green.any { matchesPattern(ver, it) }) return CompatTier.TESTED_WORKING
        if (rule.yellow.any { matchesPattern(ver, it) }) return CompatTier.UNTESTED_HIGH
        if (rule.orange.any { matchesPattern(ver, it) }) return CompatTier.UNTESTED_LOW
        return CompatTier.UNTESTED_UNKNOWN
    }

    private fun matchesPattern(version: String, pattern: String): Boolean {
        val p = pattern.trim()
        if (p == "*") return true
        if (p.startsWith(">=")) {
            val minVer = p.removePrefix(">=").trim()
            return compareVersionParts(version, minVer) >= 0
        }
        if (p.endsWith(".x", ignoreCase = true)) {
            val prefix = p.dropLast(2)
            return version == prefix || version.startsWith("$prefix.")
        }
        return version == p || version.startsWith("$p.") || version.startsWith("${p}_")
    }

    private fun parseNumericParts(ver: String): List<Int> =
        ver.substringBefore("-").split(".").mapNotNull { it.filter(Char::isDigit).toIntOrNull() }

    private fun compareVersionParts(a: String, b: String): Int {
        val pa = parseNumericParts(a)
        val pb = parseNumericParts(b)
        val len = maxOf(pa.size, pb.size)
        for (i in 0 until len) {
            val va = pa.getOrElse(i) { 0 }
            val vb = pb.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }

    private fun normalizeVersion(raw: String?): String =
        raw?.trim()?.substringBefore("_")?.ifEmpty { "unknown" } ?: "unknown"

    fun inspectAll(
        context: Context,
        catalogStatus: CatalogStatus,
        ignoredIds: Set<String>,
    ): List<DependencyCheckResult> {
        val pm = context.packageManager
        val matrix = loadActiveMatrix(context)
        val rules = matrix.rules
        val list = mutableListOf<DependencyCheckResult>()

        // --- REQUIRED ---
        list += checkQuickGlance(pm, rules["quick_glance"] ?: AppCompatRule(), ignoredIds)
        list += checkStandard(
            pm = pm,
            id = "ums_global",
            title = "UMS (Global)",
            pkg = "com.oplus.pantanal.ums",
            required = true,
            rule = rules["ums_global"] ?: AppCompatRule(),
            ignoredIds = ignoredIds,
        )
        list += checkUmsCn(context, pm, catalogStatus, rules["ums_cn"] ?: AppCompatRule(), ignoredIds)
        list += checkStandard(
            pm = pm,
            id = "card_service",
            title = "CardService",
            pkg = "com.nearme.instant.card",
            required = true,
            rule = rules["card_service"] ?: AppCompatRule(),
            ignoredIds = ignoredIds,
        )
        list += checkStandard(
            pm = pm,
            id = "system_launcher",
            title = "System Launcher",
            pkg = "com.android.launcher",
            required = true,
            rule = rules["system_launcher"] ?: AppCompatRule(),
            ignoredIds = ignoredIds,
        )

        // --- OPTIONAL ---
        list += checkCorePatch(pm, ignoredIds)
        list += checkStandard(
            pm = pm,
            id = "digital_wellbeing",
            title = "Digital Wellbeing",
            pkg = "com.coloros.digitalwellbeing",
            required = false,
            rule = rules["digital_wellbeing"] ?: AppCompatRule(),
            ignoredIds = ignoredIds,
        )
        list += checkCalculatorCombined(pm, rules["calculator"] ?: AppCompatRule(), ignoredIds)
        list += checkStandard(
            pm = pm,
            id = "clock",
            title = "Clock (CN / Patched)",
            pkg = "com.oneplus.deskclock",
            required = false,
            rule = rules["clock"] ?: AppCompatRule(),
            ignoredIds = ignoredIds,
        )
        list += checkStandard(
            pm = pm,
            id = "weather",
            title = "Weather (CN)",
            pkg = "com.coloros.weather2",
            required = false,
            rule = rules["weather"] ?: AppCompatRule(),
            ignoredIds = ignoredIds,
        )
        list += checkStandard(
            pm = pm,
            id = "wallet",
            title = "Wallet (CN)",
            pkg = "com.finshell.wallet",
            required = false,
            rule = rules["wallet"] ?: AppCompatRule(),
            ignoredIds = ignoredIds,
        )

        return list
    }

    private fun checkQuickGlance(
        pm: PackageManager,
        rule: AppCompatRule,
        ignoredIds: Set<String>,
    ): DependencyCheckResult {
        val pkg = "com.coloros.assistantscreen"
        val info = runCatching { pm.getPackageInfo(pkg, PackageManager.GET_META_DATA) }.getOrNull()
            ?: return DependencyCheckResult(
                id = "quick_glance",
                title = "Quick Glance (CN)",
                packageName = pkg,
                required = true,
                installedVersion = null,
                testedVersions = rule.green,
                tier = CompatTier.MISSING,
                statusNote = "Not installed",
                isIgnored = "quick_glance" in ignoredIds,
            )

        val ver = normalizeVersion(info.versionName)
        val label = runCatching {
            info.applicationInfo?.loadLabel(pm)?.toString().orEmpty()
        }.getOrDefault("")
        if (label.contains("Shelf", ignoreCase = true)) {
            return DependencyCheckResult(
                id = "quick_glance",
                title = "Quick Glance (CN)",
                packageName = pkg,
                required = true,
                installedVersion = ver,
                testedVersions = rule.green,
                tier = CompatTier.WRONG_VARIANT,
                statusNote = "OnePlus Shelf ($ver) detected instead of Quick Glance CN",
                isIgnored = "quick_glance" in ignoredIds,
            )
        }

        val tier = evaluateVersion(ver, rule)
        return DependencyCheckResult(
            id = "quick_glance",
            title = "Quick Glance (CN)",
            packageName = pkg,
            required = true,
            installedVersion = ver,
            testedVersions = rule.green,
            tier = tier,
            statusNote = "$ver • ${tier.label}",
            isIgnored = "quick_glance" in ignoredIds,
        )
    }

    private fun checkUmsCn(
        context: Context,
        pm: PackageManager,
        catalogStatus: CatalogStatus,
        rule: AppCompatRule,
        ignoredIds: Set<String>,
    ): DependencyCheckResult {
        val pkg = "com.oplus.pantanal.ums"
        val prefs = BridgePrefs.openUiPrefs(context)
        val savedCnVer = prefs.getString(BridgePrefs.KEY_CAPTURED_CN_UMS_VERSION, null)
            ?.takeIf { it.isNotBlank() }

        // Check if CN UMS is currently installed live on the device.
        val liveInfo = runCatching { pm.getPackageInfo(pkg, 0) }.getOrNull()
        val livePath = liveInfo?.applicationInfo?.sourceDir
        val liveIsCn = !livePath.isNullOrEmpty() && !UmsAssistantEngine.isUmsApkGlobal(livePath)
        val liveVer = liveInfo?.versionName?.let(::normalizeVersion)

        val effectiveVer = when {
            liveIsCn && liveVer != null -> liveVer
            savedCnVer != null -> normalizeVersion(savedCnVer)
            else -> null
        }

        if (effectiveVer == null) {
            return DependencyCheckResult(
                id = "ums_cn",
                title = "UMS (CN)",
                packageName = pkg,
                required = true,
                installedVersion = null,
                testedVersions = rule.green,
                tier = if (catalogStatus.hasCnSnapshot) CompatTier.UNTESTED_UNKNOWN else CompatTier.MISSING,
                statusNote = if (catalogStatus.hasCnSnapshot) {
                    "CN snapshot captured (version unknown)"
                } else {
                    "Not captured yet — run Setup Assistant"
                },
                isIgnored = "ums_cn" in ignoredIds,
            )
        }

        val tier = evaluateVersion(effectiveVer, rule)
        val suffix = if (liveIsCn) "installed" else "captured"
        return DependencyCheckResult(
            id = "ums_cn",
            title = "UMS (CN)",
            packageName = pkg,
            required = true,
            installedVersion = effectiveVer,
            testedVersions = rule.green,
            tier = tier,
            statusNote = "$effectiveVer ($suffix) • ${tier.label}",
            isIgnored = "ums_cn" in ignoredIds,
        )
    }

    private fun checkCalculatorCombined(
        pm: PackageManager,
        rule: AppCompatRule,
        ignoredIds: Set<String>,
    ): DependencyCheckResult {
        val cnInfo = runCatching { pm.getPackageInfo("com.coloros.calculator", 0) }.getOrNull()
        val glInfo = runCatching { pm.getPackageInfo("com.oneplus.calculator", 0) }.getOrNull()

        val cnVer = cnInfo?.versionName?.let(::normalizeVersion)
        val glVer = glInfo?.versionName?.let(::normalizeVersion)

        if (cnVer == null && glVer == null) {
            return DependencyCheckResult(
                id = "calculator",
                title = "Calculator",
                packageName = "com.coloros.calculator / com.oneplus.calculator",
                required = false,
                installedVersion = null,
                testedVersions = rule.green,
                tier = CompatTier.MISSING,
                statusNote = "Not installed",
                isIgnored = "calculator" in ignoredIds,
            )
        }

        val primaryVer = cnVer ?: glVer!!
        val primaryTier = evaluateVersion(primaryVer, rule)
        val versionSummary = when {
            cnVer != null && glVer != null -> "CN $cnVer • GL $glVer"
            cnVer != null -> "CN $cnVer"
            else -> "GL $glVer"
        }

        return DependencyCheckResult(
            id = "calculator",
            title = "Calculator",
            packageName = if (cnVer != null) "com.coloros.calculator" else "com.oneplus.calculator",
            required = false,
            installedVersion = versionSummary,
            testedVersions = rule.green,
            tier = primaryTier,
            statusNote = "$versionSummary • ${primaryTier.label}",
            isIgnored = "calculator" in ignoredIds,
        )
    }

    private fun checkCorePatch(
        pm: PackageManager,
        ignoredIds: Set<String>,
    ): DependencyCheckResult {
        val candidates = listOf("org.lsposed.corepatch", "com.coderstory.toolkit")
        for (pkg in candidates) {
            val info = runCatching { pm.getPackageInfo(pkg, 0) }.getOrNull()
            if (info != null) {
                val ver = normalizeVersion(info.versionName)
                return DependencyCheckResult(
                    id = "corepatch",
                    title = "CorePatch (Recommended)",
                    packageName = pkg,
                    required = false,
                    installedVersion = ver,
                    testedVersions = emptyList(),
                    tier = CompatTier.TESTED_WORKING,
                    statusNote = "$ver • Keeps UMS AI data intact during restore",
                    isIgnored = "corepatch" in ignoredIds,
                )
            }
        }
        return DependencyCheckResult(
            id = "corepatch",
            title = "CorePatch (Recommended)",
            packageName = "org.lsposed.corepatch",
            required = false,
            installedVersion = null,
            testedVersions = emptyList(),
            tier = CompatTier.MISSING,
            statusNote = "Optional — without it, UMS AI settings reset during restore",
            isIgnored = "corepatch" in ignoredIds,
        )
    }

    private fun checkStandard(
        pm: PackageManager,
        id: String,
        title: String,
        pkg: String,
        required: Boolean,
        rule: AppCompatRule,
        ignoredIds: Set<String>,
    ): DependencyCheckResult {
        val info = runCatching { pm.getPackageInfo(pkg, 0) }.getOrNull()
            ?: return DependencyCheckResult(
                id = id,
                title = title,
                packageName = pkg,
                required = required,
                installedVersion = null,
                testedVersions = rule.green,
                tier = CompatTier.MISSING,
                statusNote = "Not installed",
                isIgnored = id in ignoredIds,
            )

        val ver = normalizeVersion(info.versionName)
        val tier = evaluateVersion(ver, rule)
        return DependencyCheckResult(
            id = id,
            title = title,
            packageName = pkg,
            required = required,
            installedVersion = ver,
            testedVersions = rule.green,
            tier = tier,
            statusNote = "$ver • ${tier.label}",
            isIgnored = id in ignoredIds,
        )
    }

    suspend fun checkForUpdates(): UpdateCheckState = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL(GITHUB_RELEASES_API).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "CNWidgetBridge/${BuildConfig.VERSION_NAME}")
            }
            try {
                val code = conn.responseCode
                if (code == 404) return@runCatching UpdateCheckState.UpToDate
                if (code !in 200..299) return@runCatching UpdateCheckState.Error("HTTP $code")
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val obj = JSONObject(body)
                val tag = obj.optString("tag_name").trim().removePrefix("v").removePrefix("V")
                val htmlUrl = obj.optString("html_url", "https://github.com/xpmihail/CNWidgetBridge/releases")
                if (tag.isEmpty() || compareVersionParts(tag, BuildConfig.VERSION_NAME) <= 0) {
                    UpdateCheckState.UpToDate
                } else {
                    UpdateCheckState.UpdateAvailable(tag, htmlUrl)
                }
            } finally {
                conn.disconnect()
            }
        }.getOrElse { t ->
            UpdateCheckState.Error(t.message ?: "Network error")
        }
    }
}
