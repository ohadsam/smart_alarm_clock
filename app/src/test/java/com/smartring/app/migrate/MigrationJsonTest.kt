package com.smartring.app.migrate

import com.smartring.app.domain.model.Alarm
import com.smartring.app.domain.model.AlarmRing
import com.smartring.app.domain.model.AlarmSync
import com.smartring.app.domain.model.AlarmTemplate
import com.smartring.app.domain.model.TemplateFolder
import com.smartring.app.domain.model.TemplateLibrary
import com.smartring.app.domain.model.TemplateOps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Robolectric because `org.json` is a stub on a plain JVM. */
@RunWith(RobolectricTestRunner::class)
class MigrationJsonTest {
    private val a = Alarm(id = 7, name = "קום", hour = 6, minute = 30, repeatDaysBitmask = 0b0111110, isEnabled = true,
        rings = listOf(AlarmRing(ringtoneUri = "content://media/internal/audio/media/9")))
    private val lib = TemplateLibrary(
        listOf(TemplateFolder("f1", "בוקר")),
        listOf(AlarmTemplate("t1", "רגיל", "f1", Alarm(name = "רגיל", hour = 8))),
    )

    @Test fun roundTripKeepsAlarmsAndTemplates() {
        val back = MigrationJson.decode(MigrationJson.encode(listOf(a, a.copy(id = 8, name = "כבוי", isEnabled = false)), lib))!!
        assertEquals(2, back.alarms.size)
        assertEquals("קום", back.alarms[0].name); assertEquals(6, back.alarms[0].hour); assertEquals(0b0111110, back.alarms[0].repeatDaysBitmask)
        assertEquals(false, back.alarms[1].isEnabled)
        assertTrue(back.alarms.all { it.id == 0L })
        assertEquals(listOf("t1"), back.library.templates.map { it.id }); assertEquals("f1", back.library.templates[0].folderId)
    }

    @Test fun customRingtonesBecomeDefault() {
        val back = MigrationJson.decode(MigrationJson.encode(listOf(a), lib))!!
        assertEquals("default", back.alarms[0].rings[0].ringtoneUri)
    }

    @Test fun lockedAndChildAlarmsStayBehind() {
        val locked = a.copy(sync = AlarmSync(originDeviceId = "p", isRemoteManaged = true))
        val forChild = a.copy(sync = AlarmSync(managedForDeviceId = "c"))
        assertEquals(1, MigrationJson.decode(MigrationJson.encode(listOf(locked, forChild, a), lib))!!.alarms.size)
    }

    @Test fun otherTextIsRefusedNotCrashed() {
        assertNull(MigrationJson.decode(null)); assertNull(MigrationJson.decode("")); assertNull(MigrationJson.decode("not json"))
        assertNull(MigrationJson.decode("{\"app\":\"other\",\"alarms\":[]}"))
        assertNotNull(MigrationJson.decode("{\"app\":\"${MigrationJson.APP}\"}"))
    }

    @Test fun receivingTwiceDoesNotDouble() {
        val inc = MigrationJson.decode(MigrationJson.encode(listOf(a), lib))!!.alarms
        assertEquals(1, MigrationJson.newOnes(emptyList(), inc).size)
        assertEquals(0, MigrationJson.newOnes(listOf(a), inc).size)
    }

    @Test fun mergeAddsOnlyMissingTemplates() {
        val have = TemplateLibrary(emptyList(), listOf(AlarmTemplate("t1", "x", null, Alarm())))
        val m = TemplateOps.mergeImported(have, lib)
        assertEquals(1, m.templates.size); assertEquals(1, m.folders.size)
        val m2 = TemplateOps.mergeImported(TemplateLibrary(), lib)
        assertEquals(1, m2.templates.size)
    }
}
