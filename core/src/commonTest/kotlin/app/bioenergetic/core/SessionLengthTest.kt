package app.bioenergetic.core

import kotlin.test.Test
import kotlin.test.assertEquals

class SessionLengthTest {
    @Test
    fun timedSessionsGrowAndFullBookIsOpenEnded() {
        assertEquals(listOf(15, 30, 60, 120, null), SessionLength.entries.map { it.minutes })
    }
}
