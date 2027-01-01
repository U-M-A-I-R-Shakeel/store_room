package com.umair.storeroom.ui

import com.umair.storeroom.data.SyncCounts
import org.junit.Assert.assertEquals
import org.junit.Test

class SyncLabelTest {
    @Test
    fun `the top bar says what sync is doing`() {
        assertEquals("Sync", syncLabel(online = true, counts = SyncCounts(0, 0, 0, 0)))
        assertEquals("Offline · 3 waiting", syncLabel(online = false, counts = SyncCounts(3, 0, 0, 0)))
        assertEquals("Sync · 1 to check", syncLabel(online = true, counts = SyncCounts(3, 1, 0, 0)))
    }

    @Test
    fun `a build without a server says sync is off, not offline`() {
        assertEquals("Sync off", syncLabel(online = false, counts = SyncCounts(3, 0, 0, 0), enabled = false))
    }

    @Test
    fun `lines in a build without a server say they are saved on the phone`() {
        assertEquals("Waiting to sync", syncStatusText(com.umair.storeroom.data.SyncStatus.PENDING, syncEnabled = true))
        assertEquals("Saved on this phone", syncStatusText(com.umair.storeroom.data.SyncStatus.PENDING, syncEnabled = false))
    }
}
