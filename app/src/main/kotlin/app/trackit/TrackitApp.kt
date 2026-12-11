package app.trackit

import android.app.Application
import android.content.Context
import androidx.room.Room
import app.trackit.data.Clock
import app.trackit.data.Repo
import app.trackit.data.TrackitDb

/** Everything the app shares, built once (DESIGN §2: manual DI). */
class AppContainer(context: Context, dbName: String? = "trackit.db", val clock: Clock = Clock()) {
    val db: TrackitDb = DbFactory.open(context, dbName)
    val repo = Repo(db, clock)
    val bus = app.trackit.data.Bus()
    val sms = app.trackit.data.SmsInbox(db, repo)
}

object DbFactory {
    fun open(context: Context, name: String?): TrackitDb {
        val b = if (name == null) Room.inMemoryDatabaseBuilder(context, TrackitDb::class.java)
        else Room.databaseBuilder(context, TrackitDb::class.java, name)
            // Version 1 only ever existed in test builds before the first release.
            .fallbackToDestructiveMigrationFrom(1)
        return b.build()
    }
}

class TrackitApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        app.trackit.work.PostDueWorker.schedule(this)
        app.trackit.sms.SmsCatchUpWorker.schedule(this)
        app.trackit.sms.Notifier.channels(this)
    }
}

val Context.container: AppContainer get() = (applicationContext as TrackitApp).container
