package moe.styx.common.compose.threads

import moe.styx.common.compose.components.misc.distinctUserCount
import moe.styx.common.compose.components.misc.resolveWithMaps
import moe.styx.common.compose.http.Endpoints
import moe.styx.common.data.gateway.GatewayActivity
import moe.styx.common.data.gateway.PresenceEntry
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StyxGatewayTest {

    @Test
    fun gatewayUrlConvertsSchemeAndAlwaysUsesMainBase() {
        assertEquals("wss://api.styx.moe/gateway", Endpoints.gatewayUrl("https://api.styx.moe"))
        assertEquals("wss://api.styx.moe/gateway", Endpoints.gatewayUrl("https://api.styx.moe/"))
        assertEquals("ws://localhost:8081/gateway", Endpoints.gatewayUrl("http://localhost:8081/"))
        assertEquals("wss://api.styx.moe/gateway", Endpoints.gatewayUrl("wss://api.styx.moe/"))
        assertEquals("ws://127.0.0.1:8081/gateway", Endpoints.gatewayUrl("ws://127.0.0.1:8081"))
        assertEquals("wss://api.styx.moe/gateway", Endpoints.gatewayUrl("api.styx.moe"))
    }

    @Test
    fun activityStateHolderIgnoresPositionTicksAndNormalizesBlankEntry() {
        val holder = ActivityStateHolder()
        assertFalse(holder.update(null))
        assertFalse(holder.update(GatewayActivity("   ", playing = true, positionSeconds = 5L)))
        assertNull(holder.current())

        assertTrue(holder.update(GatewayActivity("ENTRY-1", playing = true, positionSeconds = 10L)))
        assertEquals(GatewayActivity("ENTRY-1", playing = true, positionSeconds = null), holder.current())

        // Position changes on same entry & playing state should NOT trigger updates.
        assertFalse(holder.update(GatewayActivity("entry-1", playing = true, positionSeconds = 45L)))

        // Pause state change SHOULD trigger update.
        assertTrue(holder.update(GatewayActivity("ENTRY-1", playing = false, positionSeconds = 45L)))
        assertEquals(GatewayActivity("ENTRY-1", playing = false, positionSeconds = null), holder.current())

        // Episode change SHOULD trigger update.
        assertTrue(holder.update(GatewayActivity("ENTRY-2", playing = false)))

        // Clearing activity SHOULD trigger update once.
        assertTrue(holder.update(null))
        assertFalse(holder.update(null))
    }

    @Test
    fun presenceStateStoreAppliesSnapshotUpdatesRemovesAndSorts() {
        val store = PresenceStateStore()
        val bob = PresenceEntry("u2", "bob", "dev-b", "PC")
        val alice2 = PresenceEntry("u1", "Alice", "dev-a2", "PHONE")
        val alice1 = PresenceEntry("u1", "Alice", "dev-a1", "PC")

        val snap = store.applySnapshot(listOf(bob, alice2, alice1))
        assertEquals(listOf("dev-a1", "dev-a2", "dev-b"), snap.map { it.deviceId })

        val updated = store.applyUpdated(
            bob.copy(deviceId = "DEV-B", activity = GatewayActivity("ENTRY-7", playing = true))
        )
        assertEquals(3, updated.size)
        assertEquals("ENTRY-7", updated.last().activity?.mediaEntryId)

        val removed = store.applyRemoved("DEV-A2")
        assertEquals(listOf("dev-a1", "DEV-B"), removed.map { it.deviceId })

        assertTrue(store.clear().isEmpty())
    }

    @Test
    fun resolvedPresenceFormatsMultiDeviceNamesAndCountsDistinctUsers() {
        val devices = listOf(
            PresenceEntry("USER-1", "Alice", "dev-1", "PC", deviceName = "Desktop"),
            PresenceEntry("user-1", "Alice", "dev-2", "PHONE", deviceName = "Pixel"),
            PresenceEntry("USER-2", "Bob", "dev-3", "TV", deviceName = "Living Room")
        )
        assertEquals(2, devices.distinctUserCount())
        val resolved = devices.resolveWithMaps(emptyMap(), emptyMap())
        assertEquals("Alice (Desktop)", resolved[0].displayName)
        assertEquals("Alice (Pixel)", resolved[1].displayName)
        assertEquals("Bob", resolved[2].displayName)
    }

    @Test
    fun backoffStaysWithinJitteredExponentialBounds() {
        val random = Random(42)
        for (attempt in 0..8) {
            val expectedBase = (1_000L shl attempt.coerceAtMost(10)).coerceAtMost(30_000L)
            val minBound = (expectedBase * 0.8).toLong().coerceAtLeast(500L)
            val maxBound = (expectedBase * 1.2).toLong().coerceAtMost(30_000L)
            repeat(20) {
                val delay = GatewayBackoff.nextDelayMs(attempt, random)
                assertTrue(delay in minBound..maxBound, "Attempt $attempt produced $delay outside $minBound..$maxBound")
            }
        }
    }
}
