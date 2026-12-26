package app.trackit.data

import app.trackit.core.model.AccountKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * R14-1: once, after updating to round 14 or restoring an older backup, every credit card that is not archived is
 * counted in net worth, so what is owed on it comes off. Before round 14 a card could look as if it owed the owner
 * money, so it was often switched off. Runs only once: the owner's switch stands afterwards. Returns how many cards
 * it switched on.
 */
suspend fun Repo.round14Once(): Int = withContext(Dispatchers.IO) { round14OnceNow() }

fun Repo.round14OnceNow(): Int {
    if (db.settings().get(Settings.R14_CARDS_ON) != null) return 0
    var n = 0
    db.runInTransaction {
        for (a in db.accounts().all()) {
            if (a.kind != AccountKind.CREDIT_CARD || a.archived || a.includeInNetWorth) continue
            db.accounts().update(a.copy(includeInNetWorth = true))
            n++
        }
        db.settings().put(SettingEntity(Settings.R14_CARDS_ON, "$n|${clock.today()}"))
    }
    return n
}

/** For callers outside this package that can't import the extension by name. */
object Round14 { fun Repo.once(): Int = round14OnceNow() }
