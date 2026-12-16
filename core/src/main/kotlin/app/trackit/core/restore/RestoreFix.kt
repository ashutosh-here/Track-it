package app.trackit.core.restore

/** A column of the current database, as the restore sees it. */
data class ColInfo(val name: String, val type: String, val notNull: Boolean, val hasDefault: Boolean, val pk: Boolean = false)

/** Something the restore had to do to a row: filled a value, cleared a link, or left the row out (R7-9). */
data class RestoreIssue(val table: String, val rowKey: String, val what: String, val dropped: Boolean = false)

/**
 * R7-9: an older backup must never make a restore fail over details the newer app wants. Each row is made to fit the
 * current table: columns the table lacks are dropped, required columns the backup lacks take their default or a
 * plain empty value, and a value outside an enum's choices takes the first choice. Every fix is reported so the
 * owner can see what needs details.
 */
object RestoreFix {
    /** [enums] maps "table.column" to the allowed values, first one being the fallback. */
    fun fit(
        table: String,
        cols: List<ColInfo>,
        row: Map<String, Any?>,
        enums: Map<String, List<String>> = emptyMap(),
    ): Pair<Map<String, Any?>, List<RestoreIssue>> {
        val out = LinkedHashMap<String, Any?>()
        val issues = ArrayList<RestoreIssue>()
        val key = keyOf(cols, row)
        for (c in cols) {
            val present = row.containsKey(c.name)
            var v = row[c.name]
            val allowed = enums["$table.${c.name}"]
            if (allowed != null && v != null && v.toString() !in allowed) {
                issues += RestoreIssue(table, key, "${c.name} '${v}' is not known here, set to ${allowed.first()}")
                v = allowed.first()
            }
            when {
                present && v != null -> out[c.name] = v
                present && v == null && !c.notNull -> out[c.name] = null
                c.hasDefault -> Unit // left out, so the table's own default applies
                c.pk && c.type.uppercase().contains("INT") -> Unit // a new id is given
                c.notNull -> {
                    val filled: Any = allowed?.first() ?: if (c.type.uppercase().let { it.contains("INT") || it.contains("REAL") }) 0L else ""
                    out[c.name] = filled
                    issues += RestoreIssue(table, key, "${c.name} was missing, set to ${if (filled == "") "empty" else filled}")
                }
                else -> Unit
            }
        }
        return out to issues
    }

    fun keyOf(cols: List<ColInfo>, row: Map<String, Any?>): String {
        val pk = cols.filter { it.pk }.map { row[it.name] }.filterNotNull()
        return if (pk.isNotEmpty()) pk.joinToString("/") else (row["name"] ?: row["key"] ?: "?").toString()
    }

    /** A plain summary for the "Needs details" list: per table, how many rows were fixed and how many left out. */
    fun summary(issues: List<RestoreIssue>): List<String> =
        issues.groupBy { it.table }.map { (t, l) ->
            val dropped = l.filter { it.dropped }.map { it.rowKey }.distinct().size
            val fixed = l.filter { !it.dropped }.map { it.rowKey }.distinct().size
            buildList {
                if (fixed > 0) add("$fixed ${label(t)} restored with a detail filled in")
                if (dropped > 0) add("$dropped ${label(t)} could not be restored")
            }.joinToString("; ")
        }.filter { it.isNotBlank() }

    fun label(table: String): String = when (table) {
        "txn" -> "transactions"
        "holding" -> "holdings"
        "holding_value" -> "holding values"
        "recurring" -> "repeating items"
        "account" -> "accounts"
        "category" -> "categories"
        "tag" -> "tags"
        "asset_type" -> "wealth types"
        "goal" -> "goals"
        "goal_step" -> "goal savings"
        "goal_source" -> "goal places"
        "goal_line" -> "goal set-asides"
        "goal_spend" -> "goal spends"
        else -> table.replace('_', ' ')
    }
}
