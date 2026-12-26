package app.airhand.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class DeviceSyncTest {
    private val writes = mutableListOf<String>()
    private val store = DeviceStore("relay", null) { writes.add(it) }

    private fun device(i: Int) = SavedDevice(
        code = (100000 + i).toString(), hostName = "PC-$i", server = "relay", lastUsed = i.toLong(),
    )

    @Test
    fun batchWritesOnceAndIdenticalUpdatesAreFree() {
        val cloud = (1..DeviceStore.MAX).map(::device)
        store.mergeCloud(cloud)
        val first = store.flow.value
        assertEquals(cloud.reversed(), first)
        assertEquals(first, DeviceStore("relay", writes.single()) {}.flow.value)
        store.mergeCloud(cloud.reversed())
        store.mergeCloud(emptyList())
        store.rename(first.first().id, null)
        assertSame(first, store.flow.value)
        assertEquals(1, writes.size)
    }

    @Test
    fun keepLocalIdentityAndSettingsButNeverCopyThemToReplacement() {
        val local = device(1).copy(
            alias = "work", resume = "secret", hostKey = "pin",
            autoPrivacy = true, autoHostMute = true, swapCtrlCommand = true,
        )
        val other = local.copy(server = "other")
        store.restore(local)
        store.restore(other)
        writes.clear()
        store.mergeCloud(listOf(device(1).copy(server = "RELAY", hostName = "Office")))
        assertEquals(local, store.get(local.id))
        assertEquals(0, writes.size)
        val replacement = device(2).copy(hostName = "pc-1", server = "RELAY")
        store.mergeCloud(listOf(replacement))
        assertNull(store.get(local.id))
        assertEquals(replacement, store.get(replacement.id))
        assertEquals(other, store.get(other.id))
        assertEquals(1, writes.size)
    }

    @Test
    fun deduplicatesNamedDevicesOnlyAndAppliesLimitPerServer() {
        val extra = listOf(
            device(1).copy(server = "alt", hostName = ""),
            device(2).copy(server = "alt", hostName = ""),
            device(3).copy(server = "alt", hostName = "Work"),
            device(4).copy(server = "ALT", hostName = "work"),
        )
        store.mergeCloud((1..60).map(::device) + extra)
        assertEquals((60 downTo 11).map(::device) + listOf(extra[3], extra[1], extra[0]), store.flow.value)
        assertEquals(1, writes.size)
    }
}
