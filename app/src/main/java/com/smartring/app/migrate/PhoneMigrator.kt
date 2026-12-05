package com.smartring.app.migrate

import android.content.Context
import com.smartring.app.data.repository.AlarmRepository
import com.smartring.app.data.repository.TemplateRepository
import com.smartring.app.util.AlarmScheduler
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Result of receiving a file: how many alarms and templates were added. */
data class Received(val alarms: Int, val templates: Int)

/** Writes the move-to-a-new-phone file, and reads one from the old phone. */
@Singleton
class PhoneMigrator @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val alarms: AlarmRepository,
    private val templates: TemplateRepository,
    private val scheduler: AlarmScheduler,
) {
    /** The file to hand to the share sheet (private cache; only `migrate/` is served by the FileProvider). */
    suspend fun export(): File {
        val text = MigrationJson.encode(alarms.getAllAlarms(), templates.current())
        val dir = File(ctx.cacheDir, "migrate").apply { mkdirs() }
        return File(dir, "SmartRing-backup.json").apply { writeText(text, Charsets.UTF_8) }
    }

    /** Null when [raw] is not a SmartRing move file. */
    suspend fun receive(raw: String?): Received? {
        val data = MigrationJson.decode(raw) ?: return null
        val fresh = MigrationJson.newOnes(alarms.getAllAlarms(), data.alarms)
        fresh.forEach { a ->
            val id = alarms.saveAlarm(a)
            if (a.isEnabled && !a.isFrozen) scheduler.schedule(a.copy(id = id))
        }
        return Received(fresh.size, templates.importLibrary(data.library))
    }
}
