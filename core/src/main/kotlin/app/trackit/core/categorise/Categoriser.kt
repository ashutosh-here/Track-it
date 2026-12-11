package app.trackit.core.categorise

/** A remembered choice: transactions with this key get this category and these tags (AC-1). */
data class PayeeRule(
    val kind: MatchKind,
    val key: String,
    val categoryId: Long,
    val tagIds: Set<Long>,
    val uses: Int = 1,
    val updatedAt: Long = 0,
)

data class Suggestion(val categoryId: Long, val tagIds: Set<Long>, val matchedBy: PayeeKey)

object Categoriser {
    /** Returns the first remembered choice in key order VPA → NAME → TEXT (AC-2). */
    fun suggest(keys: List<PayeeKey>, lookup: (PayeeKey) -> PayeeRule?): Suggestion? {
        for (k in keys.sortedBy { it.kind.ordinal }) {
            val rule = lookup(k) ?: continue
            return Suggestion(rule.categoryId, rule.tagIds, k)
        }
        return null
    }

    /** The rules to write after the user saves a choice: latest choice wins (AC-3). */
    fun learn(keys: List<PayeeKey>, categoryId: Long, tagIds: Set<Long>, now: Long, existing: (PayeeKey) -> PayeeRule?): List<PayeeRule> =
        keys.map { k ->
            val old = existing(k)
            PayeeRule(k.kind, k.key, categoryId, tagIds, (old?.uses ?: 0) + 1, now)
        }
}
