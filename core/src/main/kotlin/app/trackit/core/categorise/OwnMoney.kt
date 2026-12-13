package app.trackit.core.categorise

/**
 * Round 4 (R4-1): money that comes into an account but is not income. A fixed or recurring deposit paying out, or money
 * the owner sends from another of their own accounts, is the owner's own money moving, so it is a transfer in and never
 * counts as "Came in".
 */
object OwnMoney {
    private val back = Regex(
        """(?i)(redeem|redemption|maturity|matured|auto[ _-]?redeem|prin(cipal)?\s*(and|&)\s*int|premature|\b(fd|rd|td)\s*(clos|liquid|proceeds|matur)|deposit\s*(clos|matur)|liquidat)"""
    )

    /** A deposit or investment paying back the owner's own money. */
    fun looksLikeMoneyBack(text: String): Boolean = back.containsMatchIn(text)

    private fun words(name: String): List<String> =
        name.lowercase().replace(Regex("""[^a-z ]"""), " ").split(' ').filter { it.length >= 3 }

    /**
     * The credit names the owner as the payer: the owner's full name appears in it, or a UPI ID in it starts with or
     * holds the owner's first name (for example "riyaverma12@okbank" for Riya Verma). [owner] is the name as banks show it.
     */
    fun fromOwner(text: String, owner: String?): Boolean {
        val w = owner?.let(::words).orEmpty()
        if (w.isEmpty()) return false
        val t = text.lowercase()
        val flat = t.replace(Regex("""[^a-z]"""), "")
        if (w.size >= 2 && flat.contains(w.joinToString(""))) return true
        if (w.size >= 2 && w.all { Regex("""\b${Regex.escape(it)}\b""").containsMatchIn(t) }) return true
        val first = w.first()
        if (first.length < 4) return false
        return Regex("""([a-z0-9._-]+)@[a-z]+""").findAll(t).any { m -> m.groupValues[1].replace(Regex("""[^a-z]"""), "").startsWith(first) }
    }

    /** The credit comes from one of the owner's own UPI IDs. */
    fun fromOwnVpa(text: String, vpas: Set<String>): Boolean {
        if (vpas.isEmpty()) return false
        val t = text.lowercase()
        return vpas.any { it.isNotBlank() && t.contains(it.lowercase()) }
    }

    /** Any of the three: this credit is the owner's own money. */
    fun isOwnMoney(text: String, owner: String?, vpas: Set<String> = emptySet()): Boolean =
        looksLikeMoneyBack(text) || fromOwner(text, owner) || fromOwnVpa(text, vpas)
}
