package io.github.mangi.eta.agent.tool

import android.content.Context
import io.github.mangi.eta.agent.device.DeviceLocationProvider
import java.time.Clock
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.round
import kotlin.math.roundToInt
import org.json.JSONObject

/** 按需提供手机当前采用的时间环境与最近系统位置。 */
internal object DeviceContextTool {
    fun current(
        context: Context,
        clock: Clock = Clock.systemDefaultZone(),
    ): String = current(clock, DeviceLocationProvider.latest(context))

    internal fun current(
        clock: Clock,
        location: DeviceLocationProvider.Result,
    ): String {
        val localTime = ZonedDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS)
        return JSONObject()
            .put("datetime", localTime.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME))
            .put("timezone", localTime.zone.id)
            .put(
                "weekday",
                localTime.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.SIMPLIFIED_CHINESE),
            )
            .put("location", location.toJson())
            .toString()
    }

    private fun DeviceLocationProvider.Result.toJson(): JSONObject = when (this) {
        is DeviceLocationProvider.Result.Available -> {
            val wgsLat = latitude.roundCoordinate()
            val wgsLon = longitude.roundCoordinate()
            val (gcjLat, gcjLon) = wgs84ToGcj02(wgsLat, wgsLon)
            JSONObject()
                .put("latitude", wgsLat)
                .put("longitude", wgsLon)
                .put("gcj02_latitude", gcjLat.roundCoordinate())
                .put("gcj02_longitude", gcjLon.roundCoordinate())
                .put(
                    "coordinate_note",
                    if (isInChina(wgsLat, wgsLon)) {
                        "latitude/longitude 为 WGS-84；国内地图（高德/腾讯等）请使用 gcj02_latitude/gcj02_longitude"
                    } else {
                        "中国范围外 gcj02 与 WGS-84 直通一致；境外地图请直接使用 latitude/longitude"
                    },
                )
                .put("accuracy_m", accuracyMeters?.roundToInt())
                .put("age_s", ageMillis / 1_000L)
        }

        is DeviceLocationProvider.Result.Unavailable -> JSONObject().put("status", status)
    }

    private fun Double.roundCoordinate(): Double =
        round(this * COORDINATE_SCALE) / COORDINATE_SCALE

    /** WGS-84 转 GCJ-02；中国范围外直通返回原值。 */
    internal fun wgs84ToGcj02(latitude: Double, longitude: Double): Pair<Double, Double> {
        if (!isInChina(latitude, longitude)) return latitude to longitude
        var dLat = transformLat(longitude - 105.0, latitude - 35.0)
        var dLon = transformLon(longitude - 105.0, latitude - 35.0)
        val radLat = latitude / 180.0 * Math.PI
        var magic = Math.sin(radLat)
        magic = 1.0 - EE * magic * magic
        val sqrtMagic = Math.sqrt(magic)
        dLat = (dLat * 180.0) / ((A * (1.0 - EE)) / (magic * sqrtMagic) * Math.PI)
        dLon = (dLon * 180.0) / (A / sqrtMagic * Math.cos(radLat) * Math.PI)
        return (latitude + dLat) to (longitude + dLon)
    }

    internal fun isInChina(latitude: Double, longitude: Double): Boolean =
        longitude in 72.004..137.8347 && latitude in 0.8293..55.8271

    private fun transformLat(x: Double, y: Double): Double {
        var ret = -100.0 + 2.0 * x + 3.0 * y + 0.2 * y * y + 0.1 * x * y + 0.2 * Math.sqrt(Math.abs(x))
        ret += (20.0 * Math.sin(6.0 * x * Math.PI) + 20.0 * Math.sin(2.0 * x * Math.PI)) * 2.0 / 3.0
        ret += (20.0 * Math.sin(y * Math.PI) + 40.0 * Math.sin(y / 3.0 * Math.PI)) * 2.0 / 3.0
        ret += (160.0 * Math.sin(y / 12.0 * Math.PI) + 320.0 * Math.sin(y * Math.PI / 30.0)) * 2.0 / 3.0
        return ret
    }

    private fun transformLon(x: Double, y: Double): Double {
        var ret = 300.0 + x + 2.0 * y + 0.1 * x * x + 0.1 * x * y + 0.1 * Math.sqrt(Math.abs(x))
        ret += (20.0 * Math.sin(6.0 * x * Math.PI) + 20.0 * Math.sin(2.0 * x * Math.PI)) * 2.0 / 3.0
        ret += (20.0 * Math.sin(x * Math.PI) + 40.0 * Math.sin(x / 3.0 * Math.PI)) * 2.0 / 3.0
        ret += (150.0 * Math.sin(x / 12.0 * Math.PI) + 300.0 * Math.sin(x / 30.0 * Math.PI)) * 2.0 / 3.0
        return ret
    }

    private const val COORDINATE_SCALE = 100_000.0
    private const val A = 6378245.0
    private const val EE = 0.00669342162296594323
}
