package com.soheltanvir.mylivewallpaper

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.net.Uri
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import android.os.Handler
import android.os.Looper
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import java.util.Calendar
import kotlin.math.*

class TimeWallpaperService : WallpaperService() {
    companion object { const val ACTION_REFRESH = "com.soheltanvir.mylivewallpaper.REFRESH_WALLPAPER" }

    override fun onCreateEngine(): Engine = TimeEngine()

    inner class TimeEngine : Engine() {
        private val handler = Handler(Looper.getMainLooper())
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private var visible = false
        @Volatile private var cloudCover = -1
        @Volatile private var precipitation = 0.0
        @Volatile private var snowfall = 0.0
        @Volatile private var weatherCode = -1
        @Volatile private var windSpeed = 0.0
        private var weatherFetchRunning = false
        private val tick = object : Runnable {
            override fun run() {
                if (visible) {
                    refreshWeatherIfNeeded()
                    drawFrame()
                    handler.postDelayed(this, 60_000L)
                }
            }
        }
        private val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(context: android.content.Context?, intent: android.content.Intent?) { drawFrame() }
        }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            registerReceiver(receiver, android.content.IntentFilter(ACTION_REFRESH),
                android.content.Context.RECEIVER_NOT_EXPORTED)
        }

        override fun onVisibilityChanged(isVisible: Boolean) {
            visible = isVisible
            handler.removeCallbacks(tick)
            if (visible) { refreshWeatherIfNeeded(); drawFrame(); handler.postDelayed(tick, 60_000L) }
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            drawFrame()
        }

        override fun onDestroy() {
            visible = false
            handler.removeCallbacks(tick)
            try { unregisterReceiver(receiver) } catch (_: Exception) {}
            super.onDestroy()
        }

        private fun drawFrame() {
            val holder = surfaceHolder
            var canvas: Canvas? = null
            try {
                canvas = holder.lockCanvas()
                if (canvas != null) {
                    val now = Calendar.getInstance()
                    val solar = solarTimes(now)
                    val minute = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
                    val key = phaseFor(minute, solar.sunrise, solar.sunset)
                    val prefs = getSharedPreferences("wallpaper_prefs", MODE_PRIVATE)
                    val uriText = prefs.getString("image_$key", null)
                    var bitmap: Bitmap? = null
                    if (uriText != null) {
                        try { bitmap = contentResolver.openInputStream(Uri.parse(uriText))?.use { BitmapFactory.decodeStream(it) } }
                        catch (_: Exception) {}
                    }
                    if (bitmap != null) {
                        val scale = maxOf(canvas.width.toFloat() / bitmap.width, canvas.height.toFloat() / bitmap.height)
                        val w = bitmap.width * scale
                        val h = bitmap.height * scale
                        val left = (canvas.width - w) / 2f
                        val top = (canvas.height - h) / 2f
                        canvas.drawBitmap(bitmap, null, RectF(left, top, left + w, top + h), paint)
                        bitmap.recycle()
                        // Draw a subtle solar indicator over the chosen photo.
                        drawSun(canvas, minute, solar.sunrise, solar.sunset, key, false)
                        if (key == "night") drawMoon(canvas)
                    } else {
                        drawFallback(canvas, minute, solar.sunrise, solar.sunset, key)
                    }
                    // Current Dhaka weather controls clouds, rain/snow and storm atmosphere.
                    if (cloudCover >= 0) {
                        drawWeatherClouds(canvas, cloudCover, key, windSpeed, minute)
                        drawPrecipitation(canvas, precipitation, snowfall, weatherCode, minute)
                        if (weatherCode in 45..48) drawHaze(canvas, key)
                        if (weatherCode in 95..99) drawStormTint(canvas, key)
                    }
                }
            } catch (_: Exception) {
            } finally {
                if (canvas != null) holder.unlockCanvasAndPost(canvas)
            }
        }

        // Fetch current weather for Dhaka from Open-Meteo (free, no API key).
        // Cache for 20 minutes; the wallpaper remains usable offline.
        private fun refreshWeatherIfNeeded() {
            val prefs = getSharedPreferences("wallpaper_prefs", MODE_PRIVATE)
            val lastFetch = prefs.getLong("weather_fetch_time", 0L)
            cloudCover = prefs.getInt("weather_cloud_cover", -1)
            precipitation = prefs.getFloat("weather_precipitation", 0f).toDouble()
            snowfall = prefs.getFloat("weather_snowfall", 0f).toDouble()
            weatherCode = prefs.getInt("weather_code", -1)
            windSpeed = prefs.getFloat("weather_wind_speed", 0f).toDouble()
            if (System.currentTimeMillis() - lastFetch < 20 * 60 * 1000L || weatherFetchRunning) return
            weatherFetchRunning = true
            Thread {
                var connection: HttpURLConnection? = null
                try {
                    val latitude = prefs.getString("latitude", "23.8103") ?: "23.8103"
                    val longitude = prefs.getString("longitude", "90.4125") ?: "90.4125"
                    val endpoint = "https://api.open-meteo.com/v1/forecast?latitude=$latitude&longitude=$longitude&current=temperature_2m,relative_humidity_2m,precipitation,rain,snowfall,weather_code,cloud_cover,wind_speed_10m&timezone=auto"
                    connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 9000
                        readTimeout = 9000
                        requestMethod = "GET"
                    }
                    val current = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                        .getJSONObject("current")
                    val clouds = current.optInt("cloud_cover", -1)
                    val rainNow = current.optDouble("precipitation", 0.0)
                    val snowNow = current.optDouble("snowfall", 0.0)
                    val codeNow = current.optInt("weather_code", -1)
                    val windNow = current.optDouble("wind_speed_10m", 0.0)
                    if (clouds in 0..100) {
                        cloudCover = clouds
                        precipitation = rainNow.coerceAtLeast(0.0)
                        snowfall = snowNow.coerceAtLeast(0.0)
                        weatherCode = codeNow
                        windSpeed = windNow.coerceAtLeast(0.0)
                        prefs.edit()
                            .putInt("weather_cloud_cover", clouds)
                            .putFloat("weather_precipitation", precipitation.toFloat())
                            .putFloat("weather_snowfall", snowfall.toFloat())
                            .putInt("weather_code", codeNow)
                            .putFloat("weather_wind_speed", windSpeed.toFloat())
                            .putLong("weather_fetch_time", System.currentTimeMillis())
                            .apply()
                        handler.post { if (visible) drawFrame() }
                    }
                } catch (_: Exception) {
                    // Use the most recent cached weather; no network is needed to draw.
                } finally {
                    connection?.disconnect()
                    weatherFetchRunning = false
                }
            }.start()
        }

        private fun drawWeatherClouds(canvas: Canvas, cover: Int, key: String, wind: Double, minute: Int) {
            if (cover < 12) return
            val amount = ((cover - 5) / 10).coerceIn(1, 10)
            val alpha = (cover * 0.62f).roundToInt().coerceIn(18, 155)
            val cloudPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (key == "night") Color.argb(alpha, 145, 157, 180)
                        else Color.argb(alpha, 218, 224, 230)
            }
            val baseY = if (key == "night") canvas.height * 0.27f else canvas.height * 0.23f
            val drift = ((minute * (0.15 + wind / 100.0)).toInt() % maxOf(1, canvas.width))
            for (i in 0 until amount) {
                val rawX = (i * 193 + 61 + drift) % maxOf(1, canvas.width)
                val x = rawX.toFloat()
                val y = baseY + ((i * 67) % maxOf(1, (canvas.height * 0.24f).toInt())).toFloat()
                val w = canvas.width * (0.11f + (i % 3) * 0.025f)
                canvas.drawOval(RectF(x - w, y, x + w, y + w * 0.36f), cloudPaint)
                canvas.drawCircle(x - w * .28f, y, w * .30f, cloudPaint)
                canvas.drawCircle(x + w * .18f, y - w * .08f, w * .38f, cloudPaint)
            }
        }

        private fun drawPrecipitation(canvas: Canvas, rain: Double, snow: Double, code: Int, minute: Int) {
            val raining = rain > 0.02 || code in 51..67 || code in 80..82 || code in 95..99
            val snowing = snow > 0.01 || code in 71..77 || code == 85 || code == 86
            if (!raining && !snowing) return
            val intensity = if (raining) (rain * 24).roundToInt().coerceIn(18, 100) else 42
            val paintWeather = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (snowing) Color.argb(190, 245, 249, 255) else Color.argb(125, 190, 218, 245)
                strokeWidth = if (snowing) 3f else 2f
                strokeCap = Paint.Cap.ROUND
            }
            val count = if (snowing) 45 else intensity
            val xSpeed = if (snowing) 1 else 5
            val ySpeed = if (snowing) 2 else 13
            for (i in 0 until count) {
                val x = ((i * 97 + minute * xSpeed) % maxOf(1, canvas.width)).toFloat()
                val y = ((i * 139 + minute * ySpeed) % maxOf(1, canvas.height)).toFloat()
                if (snowing) canvas.drawCircle(x, y, 2.2f + (i % 3), paintWeather)
                else canvas.drawLine(x, y, x - 5f, y + 17f, paintWeather)
            }
        }

        private fun drawHaze(canvas: Canvas, key: String) {
            val haze = Paint().apply { color = if (key == "night") Color.argb(45, 170, 180, 195) else Color.argb(55, 220, 218, 205) }
            canvas.drawRect(0f, canvas.height * .30f, canvas.width.toFloat(), canvas.height.toFloat(), haze)
        }

        private fun drawStormTint(canvas: Canvas, key: String) {
            val tint = Paint().apply { color = if (key == "night") Color.argb(35, 20, 25, 45) else Color.argb(30, 75, 85, 100) }
            canvas.drawRect(0f, 0f, canvas.width.toFloat(), canvas.height.toFloat(), tint)
        }

        // Dhaka, Bangladesh default coordinates. Times follow the phone's Bangladesh local clock.
        // The app can later be extended to use device GPS for other locations.
        private fun solarTimes(cal: Calendar): Solar {
            val day = cal.get(Calendar.DAY_OF_YEAR)
            val prefs = getSharedPreferences("wallpaper_prefs", MODE_PRIVATE)
            val lat = (prefs.getString("latitude", "23.8103") ?: "23.8103").toDoubleOrNull() ?: 23.8103
            val lon = (prefs.getString("longitude", "90.4125") ?: "90.4125").toDoubleOrNull() ?: 90.4125
            val zenith = 90.833
            val sunrise = solarEvent(day, lat, lon, zenith, true)
            val sunset = solarEvent(day, lat, lon, zenith, false)
            return Solar(sunrise, sunset)
        }

        private fun solarEvent(day: Int, latitude: Double, longitude: Double, zenith: Double, rising: Boolean): Int {
            val lngHour = longitude / 15.0
            val t = day + ((if (rising) 6.0 else 18.0) - lngHour) / 24.0
            val meanAnomaly = 0.9856 * t - 3.289
            var trueLong = meanAnomaly + 1.916 * sin(Math.toRadians(meanAnomaly)) +
                0.020 * sin(2 * Math.toRadians(meanAnomaly)) + 282.634
            trueLong = (trueLong % 360 + 360) % 360
            var rightAscension = Math.toDegrees(atan(0.91764 * tan(Math.toRadians(trueLong))))
            rightAscension = (rightAscension % 360 + 360) % 360
            rightAscension += (floor(trueLong / 90) * 90) - (floor(rightAscension / 90) * 90)
            rightAscension /= 15.0
            val sinDec = 0.39782 * sin(Math.toRadians(trueLong))
            val cosDec = cos(asin(sinDec))
            val cosH = (cos(Math.toRadians(zenith)) - sinDec * sin(Math.toRadians(latitude))) /
                (cosDec * cos(Math.toRadians(latitude)))
            if (cosH > 1 || cosH < -1) return if (rising) 6 * 60 else 18 * 60
            val hourAngle = if (rising) 360 - Math.toDegrees(acos(cosH)) else Math.toDegrees(acos(cosH))
            val localMeanTime = hourAngle / 15.0 + rightAscension - 0.06571 * t - 6.622
            val utcHours = (localMeanTime - lngHour + 24.0) % 24.0
            // Bangladesh Standard Time is UTC+6.
            return (((utcHours + 6.0) % 24.0) * 60.0).roundToInt()
        }

        private fun phaseFor(now: Int, sunrise: Int, sunset: Int): String {
            val daylight = (sunset - sunrise + 1440) % 1440
            val morningEnd = (sunrise + daylight * 0.25).roundToInt() % 1440
            val eveningStart = (sunrise + daylight * 0.78).roundToInt() % 1440
            return when {
                isBetween(now, sunrise, morningEnd) -> "morning"
                isBetween(now, morningEnd, eveningStart) -> "noon"
                isBetween(now, eveningStart, sunset) -> "evening"
                else -> "night"
            }
        }

        private fun isBetween(value: Int, start: Int, end: Int): Boolean =
            if (start <= end) value >= start && value < end else value >= start || value < end

        private fun drawFallback(canvas: Canvas, minute: Int, sunrise: Int, sunset: Int, key: String) {
            val skyTop = when (key) {
                "morning" -> Color.rgb(255, 190, 120)
                "noon" -> Color.rgb(80, 180, 235)
                "evening" -> Color.rgb(230, 112, 75)
                else -> Color.rgb(10, 22, 55)
            }
            canvas.drawColor(skyTop)
            drawSun(canvas, minute, sunrise, sunset, key, true)
            val hill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(22, 101, 52) }
            val path = Path().apply {
                moveTo(0f, canvas.height * .74f)
                quadTo(canvas.width * .42f, canvas.height * .45f, canvas.width.toFloat(), canvas.height * .72f)
                lineTo(canvas.width.toFloat(), canvas.height.toFloat())
                lineTo(0f, canvas.height.toFloat())
                close()
            }
            canvas.drawPath(path, hill)
            if (key == "night") {
                val stars = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
                for (i in 0..54) {
                    val x = ((i * 73 + 29) % maxOf(1, canvas.width)).toFloat()
                    val y = ((i * 47 + 21) % maxOf(1, (canvas.height * .58f).toInt())).toFloat()
                    canvas.drawCircle(x, y, if (i % 4 == 0) 2.5f else 1.3f, stars)
                }
                // Crescent moon with a soft halo in the night sky.
                val moonX = canvas.width * 0.76f
                val moonY = canvas.height * 0.22f
                val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(38, 230, 240, 255) }
                val moon = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(245, 244, 218) }
                val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(10, 22, 55) }
                canvas.drawCircle(moonX, moonY, canvas.width * .105f, halo)
                canvas.drawCircle(moonX, moonY, canvas.width * .075f, moon)
                canvas.drawCircle(moonX + canvas.width * .032f, moonY - canvas.height * .018f,
                    canvas.width * .068f, shadow)
            }
        }

        private fun drawSun(canvas: Canvas, minute: Int, sunrise: Int, sunset: Int, key: String, showAtNight: Boolean) {
            if (key == "night" && !showAtNight) return
            val span = (sunset - sunrise + 1440) % 1440
            val elapsed = (minute - sunrise + 1440) % 1440
            val progress = (elapsed.toFloat() / maxOf(1, span)).coerceIn(0f, 1f)
            val x = canvas.width * (0.08f + 0.84f * progress)
            val y = canvas.height * (0.57f - 0.43f * sin(progress * Math.PI).toFloat())
            val sunPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (key == "evening" || key == "morning") Color.rgb(255, 205, 90) else Color.YELLOW
            }
            canvas.drawCircle(x, y, canvas.width * .065f, sunPaint)
        }


        private fun drawMoon(canvas: Canvas) {
            val moonX = canvas.width * 0.76f
            val moonY = canvas.height * 0.22f
            val radius = canvas.width * 0.075f

            // Approximate lunar phase from the 29.530588861-day synodic month.
            // Reference new moon: 2000-01-06 18:14 UTC (JD 2451550.1).
            val daysSinceEpoch = (System.currentTimeMillis() / 86_400_000.0) + 2440587.5 - 2451550.1
            val synodicMonth = 29.530588861
            val phase = ((daysSinceEpoch % synodicMonth) + synodicMonth) % synodicMonth / synodicMonth
            val illumination = (1.0 - cos(2.0 * Math.PI * phase)) / 2.0
            val waxing = phase < 0.5

            val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(38, 230, 240, 255) }
            val moon = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(245, 244, 218) }
            val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(12, 28, 58) }

            canvas.drawCircle(moonX, moonY, radius * 1.42f, halo)
            canvas.drawCircle(moonX, moonY, radius, moon)

            // Mask the unlit portion to give new/crescent/quarter/gibbous/full phases.
            val shift = (2.0 * radius * illumination).toFloat()
            val shadowX = if (waxing) moonX - (2f * radius - shift) else moonX + (2f * radius - shift)
            canvas.drawCircle(shadowX, moonY, radius * 1.015f, shadow)

            // Subtle crater marks make the lunar disc feel less like a flat icon.
            if (illumination > 0.08) {
                val crater = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(35, 120, 120, 105)
                }
                canvas.drawCircle(moonX - radius * .25f, moonY - radius * .22f, radius * .12f, crater)
                canvas.drawCircle(moonX + radius * .22f, moonY + radius * .28f, radius * .08f, crater)
            }
        }
    }

    private data class Solar(val sunrise: Int, val sunset: Int)
}
