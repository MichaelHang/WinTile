package com.wintile.app.data

import android.app.Application
import com.wintile.app.data.db.WinTileDatabase

/** Lightweight composition root for the data layer. */
class RepositoriesModule private constructor(db: WinTileDatabase) {
    val settings = SettingsRepository(db)
    val save = SaveRepository(db)
    val stats = StatsRepository(db)
    val snapshot = SnapshotRepository(db)

    companion object {
        @Volatile
        private var instance: RepositoriesModule? = null

        fun create(application: Application): RepositoriesModule =
            instance ?: synchronized(this) {
                instance ?: RepositoriesModule(WinTileDatabase.getInstance(application)).also { instance = it }
            }
    }
}
