package app.trackit.backup

import android.database.Cursor
import android.util.Base64
import androidx.sqlite.db.SupportSQLiteDatabase
import org.json.JSONArray
import org.json.JSONObject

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

    /** Replaces every table's rows with the snapshot's, in one transaction. Tables the snapshot lacks are emptied. */
    fun load(db: SupportSQLiteDatabase, bytes: ByteArray) {
        val root = JSONObject(String(bytes, Charsets.UTF_8))
        val data = root.getJSONObject("tables")
        val tables = tables(db)
        db.beginTransaction()
        try {
            db.execSQL("PRAGMA defer_foreign_keys = ON")
            for (t in tables) db.execSQL("DELETE FROM `$t`")
            for (t in tables) {
                val rows = data.optJSONArray(t) ?: continue
                val cols = columns(db, t)
                for (i in 0 until rows.length()) {
                    val o = rows.getJSONObject(i)
                    // Column names are quoted: some, like `group`, are SQL keywords.
                    val names = ArrayList<String>()
                    val args = ArrayList<Any?>()
                    for (k in o.keys()) {
                        if (k !in cols) continue
                        names += k
                        args += when (val v = o.get(k)) {
                            JSONObject.NULL -> null
                            is JSONObject -> Base64.decode(v.getString("b64"), Base64.NO_WRAP)
                            is Int -> v.toLong()
                            is Long -> v
                            is Double -> v
                            is Boolean -> if (v) 1L else 0L
                            else -> v.toString()
                        }
                    }
                    if (names.isEmpty()) continue
                    val sql = "INSERT OR REPLACE INTO `$t` (" + names.joinToString(",") { "`$it`" } + ") VALUES (" + names.joinToString(",") { "?" } + ")"
                    db.execSQL(sql, args.toTypedArray())
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }
}
