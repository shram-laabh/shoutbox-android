package com.shoutboxapp.shoutbox.data

import com.shoutboxapp.shoutbox.data.local.LegacyDataImporter
import com.shoutboxapp.shoutbox.data.local.NameDao
import com.shoutboxapp.shoutbox.data.local.NameEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import javax.inject.Inject
import javax.inject.Singleton

/** The display name the user shouts under. */
@Singleton
class NameRepository @Inject constructor(
    private val dao: NameDao,
    private val legacyDataImporter: LegacyDataImporter,
) {
    /** The saved name, or null if none. The old name is imported before the first value is emitted. */
    val name: Flow<String?> = flow {
        legacyDataImporter.importIfNeeded()
        emitAll(dao.observeName())
    }

    suspend fun setName(name: String) {
        dao.insertName(NameEntity(name = name))
    }
}
