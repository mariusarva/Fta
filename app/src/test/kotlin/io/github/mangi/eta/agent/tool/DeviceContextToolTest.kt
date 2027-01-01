package io.github.mangi.eta.agent.tool

import io.github.mangi.eta.agent.device.DeviceLocationProvider
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.Assert.assertTrue

class DeviceContextToolTest {
    @Test
    fun returnsCompactTimeAndLocationContext() {
        val result = JSONObject(
            DeviceContextTool.current(
                clock = Clock.fixed(
                    Instant.parse("2026-07-10T04:05:06.789Z"),
                    ZoneId.of("Asia/Shanghai"),
                ),
                location = DeviceLocationProvider.Result.Available(
                    latitude = 31.230416,
                    longitude = 121.473701,
                    accuracyMeters = 18.6f,
                    ageMillis = 42_900L,
                ),
            )
        )

        assertEquals(4, result.length())
        assertEquals("2026-07-10T12:05:06+08:00", result.getString("datetime"))
        assertEquals("Asia/Shanghai", result.getString("timezone"))
        assertEquals("星期五", result.getString("weekday"))
        result.getJSONObject("location").run {
            assertEquals(31.23042, getDouble("latitude"), 0.0)
            assertEquals(121.4737, getDouble("longitude"), 0.0)
            assertEquals(19, getInt("accuracy_m"))
            assertEquals(42L, getLong("age_s"))
        }
    }

    @Test
    fun keepsTimeAvailableWhenLocationIsUnavailable() {
        val result = JSONObject(
            DeviceContextTool.current(
                clock = Clock.fixed(
                    Instant.parse("2026-01-01T00:00:00Z"),
                    ZoneId.of("Asia/Kathmandu"),
                ),
                location = DeviceLocationProvider.Result.Unavailable("permission_required"),
            )
        )

        assertEquals("2026-01-01T05:45:00+05:45", result.getString("datetime"))
        assertEquals("Asia/Kathmandu", result.getString("timezone"))
        result.getJSONObject("location").run {
            assertEquals("permission_required", getString("status"))
            assertFalse(has("latitude"))
        }
    }

    @Test
    fun convertsChinaCoordinatesToGcj02AndPassesThroughOutsideChina() {
        val china = JSONObject(
            DeviceContextTool.current(
                clock = Clock.fixed(Instant.parse("2026-07-10T04:05:06Z"), ZoneId.of("Asia/Shanghai")),
                location = DeviceLocationProvider.Result.Available(39.9087, 116.3975, 5f, 1_000L),
            ),
        ).getJSONObject("location")
        assertEquals(39.9087, china.getDouble("latitude"), 1e-5)
        assertEquals(116.3975, china.getDouble("longitude"), 1e-5)
        val gcjLat = china.getDouble("gcj02_latitude")
        val gcjLon = china.getDouble("gcj02_longitude")
        assertTrue("gcj lat in Beijing range: $gcjLat", gcjLat in 39.908..39.913)
        assertTrue("gcj lon in Beijing range: $gcjLon", gcjLon in 116.399..116.409)
        assertTrue(china.getString("coordinate_note").contains("GCJ-02"))

        val (outLat, outLon) = DeviceContextTool.wgs84ToGcj02(40.7128, -74.0060)
        assertEquals(40.7128, outLat, 0.0)
        assertEquals(-74.0060, outLon, 0.0)
        val outside = JSONObject(
            DeviceContextTool.current(
                clock = Clock.fixed(Instant.parse("2026-07-10T04:05:06Z"), ZoneId.of("UTC")),
                location = DeviceLocationProvider.Result.Available(40.7128, -74.0060, null, 0L),
            ),
        ).getJSONObject("location")
        assertEquals(40.7128, outside.getDouble("gcj02_latitude"), 1e-5)
        assertEquals(-74.006, outside.getDouble("gcj02_longitude"), 1e-5)
        assertFalse(DeviceContextTool.isInChina(0.8, 100.0))
        assertTrue(DeviceContextTool.isInChina(31.2, 121.4))
    }

}
