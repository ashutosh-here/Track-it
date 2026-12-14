package app.trackit.backup

import android.database.Cursor
import android.util.Base64
import androidx.sqlite.db.SupportSQLiteDatabase
import org.json.JSONArray
import org.json.JSONObject
import app.trackit.core.restore.ColInfo
import app.trackit.core.restore.RestoreFix
import app.trackit.core.restore.RestoreIssue

/**
 * The whole database as JSON, table by table (DESIGN §7). Generic over the schema, so it needs no change when a
 * table gains a column; on load, columns the current schema lacks are skipped and missing ones take their defaults.
 */
object DbSnapshot {
    private val skip = setOf("android_metadata", "room_master_table", "sqlite_sequence")

    fun tables(db: SupportSQLiteDatabase): List<String> =
        db.query("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' ORDER BY name").use { c ->
            buildList { while (c.moveToNext()) c.getString(0).takeIf { it !in skip }?.let(::add) }
        }

    private fun columns(db: SupportSQLiteDatabase, table: String): Set<String> =
        db.query("PRAGMA table_info(`$table`)").use { c -> buildSet { val i = c.getColumnIndex("name"); while (c.moveToNext()) add(c.getString(i)) } }

    fun dump(db: SupportSQLiteDatabase): ByteArray {
        val root = JSONObject()
        root.put("schema", db.version)
        val tables = JSONObject()
        for (t in tables(db)) {
            val rows = JSONArray()
            db.query("SELECT * FROM `$t`").use { c ->
                while (c.moveToNext()) {
                    val o = JSONObject()
                    for (i in 0 until c.columnCount) {
                        val name = c.getColumnName(i)
                        when (c.getType(i)) {
                            Cursor.FIELD_TYPE_NULL -> o.put(name, JSONObject.NULL)
                            Cursor.FIELD_TYPE_INTEGER -> o.put(name, c.getLong(i))
                            Cursor.FIELD_TYPE_FLOAT -> o.put(name, c.getDouble(i))
                            Cursor.FIELD_TYPE_BLOB -> o.put(name, JSONObject().put("b64", Base64.encodeToString(c.getBlob(i), Base64.NO_WRAP)))
                            else -> o.put(name, c.getString(i))
                        }
                    }
                    rows.put(o)
                }
            }
            tables.put(t, rows)
        }
        root.put("tables", tables)
        return root.toString().toByteArray(Charsets.UTF_8)
    }

    fun schemaOf(bytes: ByteArray): Int = JSONObject(String(bytes, Charsets.UTF_8)).optInt("schema", 0)

    /** The enum columns a row must fit, first value being the fallback (R7-9). */
    val enums: Map<String, List<String>> = mapOf(
        "account.kind" to app.trackit.core.model.AccountKind.entries.map { it.name },
        "category.kind" to app.trackit.core.model.CategoryKind.entries.map { it.name },
        "category.budgetMode" to listOf("NONE") + app.trackit.core.model.BudgetMode.entries.map { it.name }.filter { it != "NONE" },
        "txn.type" to app.trackit.core.model.TxnType.entries.map { it.name },
        "recurring.kind" to listOf("BILL") + app.trackit.data.RecurringKind.entries.map { it.name }.filter { it != "BILL" },
        "recurring.unit" to listOf("MONTH", "DAY", "WEEK", "YEAR"),
        "recurring.paidFrom" to app.trackit.core.model.PaidFrom.entries.map { it.name },
        "holding.atMaturity" to app.trackit.core.wealth.AtMaturity.entries.map { it.name },
    )

    private fun colInfo(db: SupportSQLiteDatabase, table: String): List<ColInfo> =
        db.query("PRAGMA table_info(`$table`)").use { c ->
            val n = c.getColumnIndex("name"); val ty = c.getColumnIndex("type"); val nn = c.getColumnIndex("notnull")
            val df = c.getColumnIndex("dflt_value"); val pk = c.getColumnIndex("pk")
            buildList { while (c.moveToNext()) add(ColInfo(c.getString(n), c.getString(ty) ?: "", c.getInt(nn) == 1, !c.isNull(df), c.getInt(pk) > 0)) }
        }

    private fun plain(v: Any?): Any? = when (v) {
        null, JSONObject.NULL -> null
        is JSONObject -> Base64.decode(v.getString("b64"), Base64.NO_WRAP)
        is Int -> v.toLong()
        is Long -> v
        is Double -> v
        is Boolean -> if (v) 1L else 0L
        else -> v.toString()
    }

    /**
     * Replaces every table's rows with the snapshot's, in one transaction. Tables the snapshot lacks are emptied.
     * R7-9: it never fails over a detail an older backup lacks. Each row is made to fit the current table
     * ([RestoreFix]); a row that still cannot go in is left out, and a link to something the backup does not have is
     * cleared, or the row left out where the link is required. Everything it had to do is returned. Only a file that
     * is not valid JSON at all makes it throw, and then nothing has changed.
     */
    fun load(db: SupportSQLiteDatabase, bytes: ByteArray): List<RestoreIssue> {
        val root = JSONObject(String(bytes, Charsets.UTF_8))
        val data = root.getJSONObject("tables")
        val tables = tables(db)
        val issues = ArrayList<RestoreIssue>()
        db.beginTransaction()
        try {
            db.execSQL("PRAGMA defer_foreign_keys = ON")
            for (t in tables) db.execSQL("DELETE FROM `$t`")
            for (t in tables) {
                val rows = data.optJSONArray(t) ?: continue
                val cols = colInfo(db, t)
                for (i in 0 until rows.length()) {
                    val o = rows.optJSONObject(i) ?: continue
                    val raw = LinkedHashMap<String, Any?>()
                    for (k in o.keys()) raw[k] = plain(o.opt(k))
                    val (row, fixes) = RestoreFix.fit(t, cols, raw, enums)
                    // Column names are quoted: some, like `group`, are SQL keywords.
                    val names = row.keys.toList()
                    val ok = runCatching {
                        if (names.isEmpty()) db.execSQL("INSERT OR REPLACE INTO `$t` DEFAULT VALUES")
                        else db.execSQL(
                            "INSERT OR REPLACE INTO `$t` (" + names.joinToString(",") { "`$it`" } + ") VALUES (" + names.joinToString(",") { "?" } + ")",
                            names.map { row[it] }.toTypedArray(),
                        )
                    }.isSuccess
                    issues += fixes
                    if (!ok) issues += RestoreIssue(t, RestoreFix.keyOf(cols, raw), "could not be restored", dropped = true)
                }
            }
            issues += repairLinks(db)
            issues += repairSoftLinks(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return issues
    }

    /**
     * R7-9: links the database does not enforce (a spend's category, account or repeating item; a repeating item's
     * category, account or holding; a deposit's payout bank). One that points to a row the backup does not have is
     * cleared, so the spend or item is kept and shows as needing a category or account.
     */
    private val softLinks = listOf(
        Triple("txn", "categoryId", "category"), Triple("txn", "accountId", "account"), Triple("txn", "toAccountId", "account"),
        Triple("txn", "recurringId", "recurring"), Triple("recurring", "categoryId", "category"), Triple("recurring", "accountId", "account"),
        Triple("recurring", "toAccountId", "account"), Triple("recurring", "holdingId", "holding"), Triple("holding", "maturityAccountId", "account"),
    )

    private fun repairSoftLinks(db: SupportSQLiteDatabase): List<RestoreIssue> {
        val out = ArrayList<RestoreIssue>()
        for ((table, col, parent) in softLinks) {
            val cols = runCatching { colInfo(db, table) }.getOrDefault(emptyList())
            val c = cols.firstOrNull { it.name == col } ?: continue
            if (c.notNull || runCatching { colInfo(db, parent) }.getOrDefault(emptyList()).none { it.name == "id" }) continue
            val where = "`$col` IS NOT NULL AND `$col` NOT IN (SELECT `id` FROM `$parent`)"
            val keys = db.query("SELECT * FROM `$table` WHERE $where").use { q ->
                buildList {
                    while (q.moveToNext()) add(RestoreFix.keyOf(cols, cols.associate { k -> k.name to q.getColumnIndex(k.name).takeIf { it >= 0 && !q.isNull(it) }?.let { q.getString(it) } }))
                }
            }
            if (keys.isEmpty()) continue
            db.execSQL("UPDATE `$table` SET `$col` = NULL WHERE $where")
            for (k in keys) out += RestoreIssue(table, k, "link to a missing ${RestoreFix.label(parent)} entry was cleared")
        }
        return out
    }

    /** Links to rows the backup does not have: cleared where the link may be empty, otherwise the row is left out. */
    private fun repairLinks(db: SupportSQLiteDatabase): List<RestoreIssue> {
        val out = ArrayList<RestoreIssue>()
        repeat(5) {
            val bad = db.query("PRAGMA foreign_key_check").use { c ->
                buildList { while (c.moveToNext()) add(Triple(c.getString(0), c.getLong(1), c.getInt(3)) to c.getString(2)) }
            }
            if (bad.isEmpty()) return out
            for ((k, parent) in bad) {
                val (table, rowid, fkid) = k
                val from = db.query("PRAGMA foreign_key_list(`$table`)").use { c ->
                    val idI = c.getColumnIndex("id"); val fromI = c.getColumnIndex("from")
                    buildList { while (c.moveToNext()) if (c.getInt(idI) == fkid) add(c.getString(fromI)) }
                }
                val cols = colInfo(db, table)
                val nullable = from.isNotEmpty() && from.all { f -> cols.firstOrNull { it.name == f }?.notNull == false }
                val key = runCatching {
                    db.query("SELECT * FROM `$table` WHERE rowid = ?", arrayOf<Any?>(rowid)).use { c ->
                        if (!c.moveToFirst()) "?" else RestoreFix.keyOf(cols, cols.associate { col -> col.name to c.getColumnIndex(col.name).takeIf { it >= 0 && !c.isNull(it) }?.let { c.getString(it) } })
                    }
                }.getOrDefault("?")
                if (nullable) {
                    db.execSQL("UPDATE `$table` SET " + from.joinToString(",") { "`$it` = NULL" } + " WHERE rowid = ?", arrayOf<Any?>(rowid))
                    out += RestoreIssue(table, key, "link to a missing ${RestoreFix.label(parent)} entry was cleared")
                } else {
                    db.execSQL("DELETE FROM `$table` WHERE rowid = ?", arrayOf<Any?>(rowid))
                    out += RestoreIssue(table, key, "pointed to a missing ${RestoreFix.label(parent)} entry", dropped = true)
                }
            }
        }
        return out
    }
}
