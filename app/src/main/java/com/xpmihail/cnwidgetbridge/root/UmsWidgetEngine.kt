package com.xpmihail.cnwidgetbridge.root

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class UmsWidgetEntry(
    val type: Int,
    val name: String,
    val packageName: String,
    val displayArea: Int,
    val reservedFlag: Int,
    val distributeType: String = "",
) {
    val isVisible: Boolean
        get() = displayArea > 0 && reservedFlag == 0
}

@Serializable
data class WidgetPackExport(
    val version: Int = 1,
    val widgets: List<UmsWidgetEntry>,
)

data class CatalogStatus(
    val hasStockBackup: Boolean,
    val hasCnSnapshot: Boolean,
    val totalWidgets: Int,
    val visibleWidgets: Int,
)

object UmsWidgetEngine {

    private const val UMS_PKG = "com.oplus.pantanal.ums"
    private const val UMS_DB = "/data/data/$UMS_PKG/databases/card_configs"
    private const val UMS_PREFS = "/data/data/$UMS_PKG/shared_prefs/card_config.xml"

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
    }

    private fun backupDir(context: Context): File = File(context.filesDir, "ums_backups").apply {
        if (!exists()) mkdirs()
    }

    private fun stockBackupDir(context: Context): File = File(backupDir(context), "stock")
    private fun cnSnapshotDir(context: Context): File = File(backupDir(context), "cn_snapshot")

    // Known broken / China-only widgets hidden by the "Recommended Cleanup" preset.
    private val BROKEN_CN_KEYWORDS = listOf(
        "百度地图", "百度文库", "文心一言", "ErnieBot", "小游戏", "快应用中心",
        "央广", "云听", "驾考", "游戏中心", "我的车辆", "小程序", "欧姆龙",
        "停车助手", "万年历", "景区导览", "主题商店", "热榜", "视频彩铃",
        "儿歌", "买房", "房产", "福利中心", "腾讯健康", "网易新闻", "打车聚合",
        "火车票预订", "快递", "出行", "股市", "股票", "Baidu", "Mini games",
        "CNR", "Omron", "Parking", "Scenic", "Theme Store", "Trending",
    )

    // Common Chinese widget names -> clean English names.
    private val CN_TRANSLATIONS = mapOf(
        "电池" to "Battery",
        "手机故障" to "Phone Troubles",
        "乐划锁屏" to "Pictorial",
        "今日简报" to "AI Daily Brief",
        "屏幕使用时间" to "Screen Time",
        "天气" to "Weather",
        "时钟" to "Clock",
        "日历" to "Calendar",
        "便签" to "Notes",
        "小布建议" to "AI Suggest",
        "小布指令" to "Breeno Routines",
        "小布助手" to "Breeno Assistant",
        "文件管理" to "My Files",
        "录音" to "Recorder",
        "计步" to "Step Tracker",
        "计算器" to "Calculator",
        "红外遥控" to "IR Remote",
        "我的设备" to "My Devices",
        "组件盒子" to "Widget Box",
        "答案之书" to "Book of Answers",
        "心情日记" to "Mood Diary",
        "相册" to "Photos",
        "常用联系人" to "Frequent Contacts",
        "应用建议" to "App Suggestions",
        "音乐" to "Music Hub",
    )

    private val WEATHER_CLOCK_2X2_TYPES = setOf(100512, 100513, 100520, 222220154, 222220156)
    private val WEATHER_CLOCK_2X4_TYPES = setOf(100514, 100515, 100521, 222220158)
    private const val AI_BRIEF_2X1_TYPE = 10000935

    suspend fun getStatus(context: Context): CatalogStatus = withContext(Dispatchers.IO) {
        val hasStock = File(stockBackupDir(context), "card_configs").isFile
        val hasCn = File(cnSnapshotDir(context), "card_configs").isFile
        val widgets = loadWidgets(context)
        CatalogStatus(
            hasStockBackup = hasStock,
            hasCnSnapshot = hasCn,
            totalWidgets = widgets.size,
            visibleWidgets = widgets.count { it.isVisible },
        )
    }

    /**
     * Snapshots the user's current UMS database & prefs as their stock backup
     * (only once, unless [overwrite] is true).
     */
    suspend fun ensureStockBackup(context: Context, overwrite: Boolean = false): Boolean =
        withContext(Dispatchers.IO) {
            val dir = stockBackupDir(context)
            val dbBackup = File(dir, "card_configs")
            if (dbBackup.isFile && !overwrite) return@withContext true
            dir.mkdirs()
            val prefsBackup = File(dir, "card_config.xml")
            val res = RootShell.exec(
                "cp -f $UMS_DB ${dbBackup.absolutePath}",
                "cp -f $UMS_PREFS ${prefsBackup.absolutePath} 2>/dev/null || true",
                "chmod 644 ${dbBackup.absolutePath} ${prefsBackup.absolutePath} 2>/dev/null || true",
            )
            res.isSuccess && dbBackup.isFile
        }

    /**
     * Captures the currently active UMS database as the CN catalog snapshot
     * (after user triggers CN UMS / AIPCC).
     */
    suspend fun captureCnSnapshot(context: Context): Boolean = withContext(Dispatchers.IO) {
        val dir = cnSnapshotDir(context).apply { mkdirs() }
        val dbSnap = File(dir, "card_configs")
        val prefsSnap = File(dir, "card_config.xml")
        val res = RootShell.exec(
            "cp -f $UMS_DB ${dbSnap.absolutePath}",
            "cp -f $UMS_PREFS ${prefsSnap.absolutePath} 2>/dev/null || true",
            "chmod 644 ${dbSnap.absolutePath} ${prefsSnap.absolutePath} 2>/dev/null || true",
        )
        res.isSuccess && dbSnap.isFile
    }

    /**
     * Merges the backed-up Stock Global UMS catalog with the captured CN UMS catalog
     * (inserting all CN-exclusive widget types while preserving stock Global entries).
     */
    suspend fun mergeCnAndGlobal(context: Context): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val stockDbFile = File(stockBackupDir(context), "card_configs")
            val cnDbFile = File(cnSnapshotDir(context), "card_configs")
            require(stockDbFile.isFile) { "Stock backup not found. Create a Stock Backup first." }
            require(cnDbFile.isFile) { "CN catalog snapshot not found. Trigger CN UMS and tap Capture CN Catalog first." }

            val workDb = File(context.cacheDir, "ums_merge_work.db")
            stockDbFile.copyTo(workDb, overwrite = true)

            var addedCount = 0
            SQLiteDatabase.openDatabase(workDb.absolutePath, null, SQLiteDatabase.OPEN_READWRITE).use { target ->
                val table = findCardTable(target) ?: error("Could not find card config table in UMS DB")
                val existingTypes = mutableSetOf<Int>()
                target.rawQuery("SELECT type FROM $table", null).use { c ->
                    while (c.moveToNext()) existingTypes.add(c.getInt(0))
                }

                SQLiteDatabase.openDatabase(cnDbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { cnDb ->
                    cnDb.rawQuery("SELECT * FROM $table", null).use { c ->
                        val typeIdx = c.getColumnIndex("type")
                        if (typeIdx < 0) error("Missing 'type' column in UMS DB")
                        target.beginTransaction()
                        try {
                            while (c.moveToNext()) {
                                val t = c.getInt(typeIdx)
                                if (t !in existingTypes) {
                                    val cv = ContentValues()
                                    for (i in 0 until c.columnCount) {
                                        val col = c.getColumnName(i)
                                        when (c.getType(i)) {
                                            android.database.Cursor.FIELD_TYPE_INTEGER -> cv.put(col, c.getLong(i))
                                            android.database.Cursor.FIELD_TYPE_FLOAT -> cv.put(col, c.getDouble(i))
                                            android.database.Cursor.FIELD_TYPE_STRING -> cv.put(col, c.getString(i))
                                            android.database.Cursor.FIELD_TYPE_BLOB -> cv.put(col, c.getBlob(i))
                                            else -> cv.putNull(col)
                                        }
                                    }
                                    if (target.insertWithOnConflict(table, null, cv, SQLiteDatabase.CONFLICT_IGNORE) != -1L) {
                                        addedCount++
                                    }
                                }
                            }
                            target.setTransactionSuccessful()
                        } finally {
                            target.endTransaction()
                        }
                    }
                }
            }

            pushDbToUms(workDb)
            // If `uninstall-system-updates` cleared UMS data, restore backed-up stock prefs too
            // so UMS recognizes the database as initialized instead of resetting it.
            val stockPrefs = File(stockBackupDir(context), "card_config.xml")
            if (stockPrefs.isFile) {
                restorePrefsIfMissing(stockPrefs)
            }
            workDb.delete()
            addedCount
        }
    }

    /**
     * Reverts UMS back to the user's original backed-up Stock Global database & prefs.
     */
    suspend fun revertToStock(context: Context): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val stockDb = File(stockBackupDir(context), "card_configs")
            val stockPrefs = File(stockBackupDir(context), "card_config.xml")
            require(stockDb.isFile) { "No stock backup found to restore." }
            pushDbToUms(stockDb)
            if (stockPrefs.isFile) {
                val uid = getUmsUid()
                RootShell.exec(
                    "cp -f ${stockPrefs.absolutePath} $UMS_PREFS",
                    "chown $uid:$uid $UMS_PREFS",
                    "chmod 660 $UMS_PREFS",
                )
            }
        }
    }

    suspend fun loadWidgets(context: Context): List<UmsWidgetEntry> = withContext(Dispatchers.IO) {
        val workDb = pullUmsDb(context) ?: return@withContext emptyList()
        try {
            SQLiteDatabase.openDatabase(workDb.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                val table = findCardTable(db) ?: return@withContext emptyList()
                val cols = getTableColumns(db, table)
                val nameCol = listOf("name", "cardName", "title").firstOrNull { it in cols } ?: return@withContext emptyList()
                val pkgCol = listOf("packageName", "pkgName").firstOrNull { it in cols }
                val areaCol = "displayArea".takeIf { it in cols }
                val resCol = "reservedFlag".takeIf { it in cols }
                val distCol = "distributeType".takeIf { it in cols }

                val select = buildString {
                    append("SELECT type, $nameCol")
                    append(if (pkgCol != null) ", $pkgCol" else ", ''")
                    append(if (areaCol != null) ", $areaCol" else ", 3")
                    append(if (resCol != null) ", $resCol" else ", 0")
                    append(if (distCol != null) ", $distCol" else ", ''")
                    append(" FROM $table ORDER BY $nameCol COLLATE NOCASE ASC")
                }

                val list = mutableListOf<UmsWidgetEntry>()
                db.rawQuery(select, null).use { c ->
                    while (c.moveToNext()) {
                        list.add(
                            UmsWidgetEntry(
                                type = c.getInt(0),
                                name = c.getString(1) ?: "Widget ${c.getInt(0)}",
                                packageName = c.getString(2) ?: "",
                                displayArea = c.getInt(3),
                                reservedFlag = c.getInt(4),
                                distributeType = c.getString(5) ?: "",
                            ),
                        )
                    }
                }
                list
            }
        } catch (_: Throwable) {
            emptyList()
        } finally {
            workDb.delete()
        }
    }

    suspend fun setWidgetVisibility(context: Context, type: Int, visible: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            mutateUmsDb(context) { db, table, cols ->
                val cv = ContentValues()
                if ("displayArea" in cols) cv.put("displayArea", if (visible) 3 else 0)
                if ("reservedFlag" in cols) cv.put("reservedFlag", if (visible) 0 else 1)
                db.update(table, cv, "type = ?", arrayOf(type.toString()))
            }
        }

    suspend fun renameWidget(context: Context, type: Int, newName: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            mutateUmsDb(context) { db, table, cols ->
                val nameCol = listOf("name", "cardName", "title").firstOrNull { it in cols } ?: return@mutateUmsDb
                val cv = ContentValues().apply { put(nameCol, newName.trim()) }
                db.update(table, cv, "type = ?", arrayOf(type.toString()))
            }
        }

    suspend fun applyCleanupPreset(context: Context): Result<Int> = withContext(Dispatchers.IO) {
        var hiddenCount = 0
        val res = mutateUmsDb(context) { db, table, cols ->
            val nameCol = listOf("name", "cardName", "title").firstOrNull { it in cols } ?: return@mutateUmsDb
            db.rawQuery("SELECT type, $nameCol FROM $table", null).use { c ->
                while (c.moveToNext()) {
                    val type = c.getInt(0)
                    val name = c.getString(1) ?: ""
                    if (BROKEN_CN_KEYWORDS.any { kw -> name.contains(kw, ignoreCase = true) }) {
                        val cv = ContentValues()
                        if ("displayArea" in cols) cv.put("displayArea", 0)
                        if ("reservedFlag" in cols) cv.put("reservedFlag", 1)
                        hiddenCount += db.update(table, cv, "type = ?", arrayOf(type.toString()))
                    }
                }
            }
        }
        res.map { hiddenCount }
    }

    suspend fun applyTranslationPreset(context: Context): Result<Int> = withContext(Dispatchers.IO) {
        var translatedCount = 0
        val res = mutateUmsDb(context) { db, table, cols ->
            val nameCol = listOf("name", "cardName", "title").firstOrNull { it in cols } ?: return@mutateUmsDb
            db.rawQuery("SELECT type, $nameCol FROM $table", null).use { c ->
                while (c.moveToNext()) {
                    val type = c.getInt(0)
                    val name = c.getString(1) ?: ""
                    val translated = CN_TRANSLATIONS.entries.firstOrNull { (cn, _) ->
                        name == cn || name.startsWith(cn)
                    }?.let { (cn, en) ->
                        if (name == cn) en else name.replaceFirst(cn, en)
                    }
                    if (translated != null && translated != name) {
                        val cv = ContentValues().apply { put(nameCol, translated) }
                        translatedCount += db.update(table, cv, "type = ?", arrayOf(type.toString()))
                    }
                }
            }
        }
        res.map { translatedCount }
    }

    suspend fun applyWeatherClockEditFix(context: Context): Result<Int> = withContext(Dispatchers.IO) {
        var updated = 0
        val res = mutateUmsDb(context) { db, table, cols ->
            fun patchTypes(types: Set<Int>, settingUrl: String) {
                for (t in types) {
                    val cv = ContentValues()
                    if ("settingUrl" in cols) cv.put("settingUrl", settingUrl)
                    if ("packageName" in cols) cv.put("packageName", "com.oneplus.deskclock")
                    if ("componentName" in cols) cv.put("componentName", "")
                    if (cv.size() > 0) {
                        updated += db.update(table, cv, "type = ?", arrayOf(t.toString()))
                    }
                }
            }
            patchTypes(WEATHER_CLOCK_2X2_TYPES, "com.oplus.alarmclock.WEATHER_CLOCK_STYLE_SETTING_2X2")
            patchTypes(WEATHER_CLOCK_2X4_TYPES, "com.oplus.alarmclock.WEATHER_CLOCK_STYLE_SETTING_2X4")
        }
        res.map { updated }
    }

    suspend fun restoreAiDailyBrief2x1(context: Context): Result<Int> = withContext(Dispatchers.IO) {
        var updated = 0
        val res = mutateUmsDb(context) { db, table, cols ->
            val cv = ContentValues()
            if ("displayArea" in cols) cv.put("displayArea", 3)
            if ("reservedFlag" in cols) cv.put("reservedFlag", 0)
            if ("distributeType" in cols) cv.put("distributeType", "1,2")
            if ("showTitle" in cols) cv.put("showTitle", 1)
            if (cv.size() > 0) {
                updated = db.update(table, cv, "type = ?", arrayOf(AI_BRIEF_2X1_TYPE.toString()))
            }
        }
        res.map { updated }
    }

    suspend fun exportWidgetPackJson(context: Context): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val widgets = loadWidgets(context)
            json.encodeToString(WidgetPackExport(widgets = widgets))
        }
    }

    suspend fun importWidgetPackJson(context: Context, rawJson: String): Result<Int> =
        withContext(Dispatchers.IO) {
            val pack = runCatching { json.decodeFromString<WidgetPackExport>(rawJson) }
                .getOrElse { return@withContext Result.failure(it) }
            var applied = 0
            val res = mutateUmsDb(context) { db, table, cols ->
                val nameCol = listOf("name", "cardName", "title").firstOrNull { it in cols }
                for (w in pack.widgets) {
                    val cv = ContentValues()
                    if (nameCol != null) cv.put(nameCol, w.name)
                    if ("displayArea" in cols) cv.put("displayArea", w.displayArea)
                    if ("reservedFlag" in cols) cv.put("reservedFlag", w.reservedFlag)
                    if (w.distributeType.isNotEmpty() && "distributeType" in cols) {
                        cv.put("distributeType", w.distributeType)
                    }
                    applied += db.update(table, cv, "type = ?", arrayOf(w.type.toString()))
                }
            }
            res.map { applied }
        }

    private suspend fun mutateUmsDb(
        context: Context,
        block: (SQLiteDatabase, String, Set<String>) -> Unit,
    ): Result<Unit> = runCatching {
        ensureStockBackup(context)
        val workDb = pullUmsDb(context) ?: error("Failed to read UMS database (check root access)")
        try {
            SQLiteDatabase.openDatabase(workDb.absolutePath, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
                val table = findCardTable(db) ?: error("Could not find UMS card_config table")
                val cols = getTableColumns(db, table)
                db.beginTransaction()
                try {
                    block(db, table, cols)
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
            }
            pushDbToUms(workDb)
        } finally {
            workDb.delete()
        }
    }

    private suspend fun pullUmsDb(context: Context): File? {
        val out = File(context.cacheDir, "ums_work_${System.currentTimeMillis()}.db")
        val res = RootShell.exec(
            "cp -f $UMS_DB ${out.absolutePath}",
            "chmod 666 ${out.absolutePath}",
        )
        return if (res.isSuccess && out.isFile) out else null
    }

    private suspend fun pushDbToUms(localDb: File) {
        val uid = getUmsUid()
        val dbDir = "/data/data/$UMS_PKG/databases"
        val res = RootShell.exec(
            "am force-stop $UMS_PKG",
            "mkdir -p $dbDir",
            "chown $uid:$uid $dbDir",
            "chmod 771 $dbDir",
            "rm -f ${UMS_DB}-wal ${UMS_DB}-shm",
            "cp -f ${localDb.absolutePath} $UMS_DB",
            "chown $uid:$uid $UMS_DB",
            "chmod 660 $UMS_DB",
            "restorecon -R $dbDir 2>/dev/null || true",
        )
        require(res.isSuccess) { "Failed to write UMS database back to $UMS_DB" }
    }

    private suspend fun restorePrefsIfMissing(stockPrefs: File) {
        val uid = getUmsUid()
        val prefsDir = "/data/data/$UMS_PKG/shared_prefs"
        RootShell.exec(
            "if [ ! -f $UMS_PREFS ]; then mkdir -p $prefsDir && chown $uid:$uid $prefsDir && chmod 771 $prefsDir && cp -f ${stockPrefs.absolutePath} $UMS_PREFS && chown $uid:$uid $UMS_PREFS && chmod 660 $UMS_PREFS && (restorecon -R $prefsDir 2>/dev/null || true); fi",
        )
    }

    private suspend fun getUmsUid(): String {
        val r = RootShell.exec("stat -c '%u' /data/data/$UMS_PKG")
        return r.out.firstOrNull()?.trim()?.takeIf { it.all(Char::isDigit) } ?: "1000"
    }

    private fun findCardTable(db: SQLiteDatabase): String? {
        db.rawQuery(
            "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'android_%' AND name NOT LIKE 'sqlite_%'",
            null,
        ).use { c ->
            val tables = mutableListOf<String>()
            while (c.moveToNext()) tables.add(c.getString(0))
            return tables.firstOrNull { it.contains("card", ignoreCase = true) } ?: tables.firstOrNull()
        }
    }

    private fun getTableColumns(db: SQLiteDatabase, table: String): Set<String> {
        val cols = mutableSetOf<String>()
        db.rawQuery("PRAGMA table_info($table)", null).use { c ->
            val nameIdx = c.getColumnIndex("name")
            while (c.moveToNext()) {
                if (nameIdx >= 0) cols.add(c.getString(nameIdx))
            }
        }
        return cols
    }
}
