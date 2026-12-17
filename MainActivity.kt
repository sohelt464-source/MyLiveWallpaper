package com.soheltanvir.mylivewallpaper

import android.app.Activity
import android.Manifest
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.app.TimePickerDialog
import android.app.WallpaperManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.Calendar

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("wallpaper_prefs", MODE_PRIVATE) }
    private val slots = listOf(
        Slot("সকাল", "morning", "06:00", 6 * 60, 11 * 60 + 59),
        Slot("দুপুর", "noon", "12:00", 12 * 60, 16 * 60 + 59),
        Slot("সন্ধ্যা", "evening", "17:00", 17 * 60, 19 * 60 + 59),
        Slot("রাত", "night", "20:00", 20 * 60, 5 * 60 + 59)
    )
    private val requestCodes = mapOf(101 to "morning", 102 to "noon", 103 to "evening", 104 to "night")
    private lateinit var root: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
    }

    private fun buildUi() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(22, 26, 22, 24)
            setBackgroundColor(0xFFF0FDF4.toInt())
        }
        val title = TextView(this).apply {
            text = "🌿 My Live Wallpaper"
            textSize = 25f
            setTextColor(0xFF14532D.toInt())
            gravity = Gravity.CENTER
        }
        root.addView(title, matchWrap())
        val intro = TextView(this).apply {
            text = "প্রতিটি সময়ের জন্য নিজের ছবি ও সময় বেছে নাও। তারপর লাইভ ওয়ালপেপার সেট করো।"
            textSize = 15f
            setTextColor(0xFF166534.toInt())
            setPadding(0, 14, 0, 18)
        }
        root.addView(intro, matchWrap())

        val locationButton = Button(this).apply {
            text = "📍 আমার এলাকার আবহাওয়া ব্যবহার করো"
            setOnClickListener { requestDeviceLocation() }
        }
        root.addView(locationButton, matchWrap())
        val locationStatus = TextView(this).apply {
            text = if (prefs.getBoolean("use_device_location", false)) "নিজের এলাকার লোকেশন সংরক্ষিত" else "ডিফল্ট লোকেশন: ঢাকা, বাংলাদেশ"
            textSize = 13f
            setTextColor(0xFF475569.toInt())
            setPadding(0, 4, 0, 12)
        }
        root.addView(locationStatus, matchWrap())

        slots.forEachIndexed { index, slot ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(16, 12, 16, 12)
                setBackgroundColor(0xFFFFFFFF.toInt())
            }
            val heading = TextView(this).apply {
                text = when (slot.key) {
                    "morning" -> "🌅 ${slot.label}"
                    "noon" -> "☀️ ${slot.label}"
                    "evening" -> "🌇 ${slot.label}"
                    else -> "🌙 ${slot.label}"
                }
                textSize = 19f
                setTextColor(0xFF14532D.toInt())
            }
            card.addView(heading, matchWrap())
            val timeView = TextView(this).apply {
                textSize = 14f
                setTextColor(0xFF475569.toInt())
                text = "সময়: ${prefs.getString("time_${slot.key}", slot.defaultTime)}"
                tag = "time_${slot.key}"
            }
            card.addView(timeView, matchWrap())
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            val timeButton = Button(this).apply {
                text = "সময় বদলাও"
                setOnClickListener { chooseTime(slot.key, timeView) }
            }
            val imageButton = Button(this).apply {
                text = "ছবি বেছে নাও"
                setOnClickListener { chooseImage(slot.key) }
            }
            row.addView(timeButton, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(imageButton, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            card.addView(row, matchWrap())
            val params = matchWrap().apply { bottomMargin = 12 }
            root.addView(card, params)
        }

        val apply = Button(this).apply {
            text = "লাইভ ওয়ালপেপার সেট করো"
            textSize = 17f
            setTextColor(0xFFFFFFFF.toInt())
            setBackgroundColor(0xFF15803D.toInt())
            setOnClickListener {
                val intent = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).apply {
                    putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                        android.content.ComponentName(this@MainActivity, TimeWallpaperService::class.java))
                }
                startActivity(intent)
            }
        }
        root.addView(apply, matchWrap())
        val scroll = android.widget.ScrollView(this).apply { addView(root) }
        setContentView(scroll)
    }


    private val locationPermissionRequest = 701

    private fun requestDeviceLocation() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
            checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), locationPermissionRequest)
            return
        }
        readDeviceLocation()
    }

    private fun readDeviceLocation() {
        val manager = getSystemService(LOCATION_SERVICE) as LocationManager
        try {
            val providers = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
            val last = providers.mapNotNull { provider ->
                try { manager.getLastKnownLocation(provider) } catch (_: SecurityException) { null }
            }.maxByOrNull { it.time }
            if (last != null && System.currentTimeMillis() - last.time < 24 * 60 * 60 * 1000L) {
                saveDeviceLocation(last)
                Toast.makeText(this, "তোমার এলাকার লোকেশন সেট হয়েছে", Toast.LENGTH_LONG).show()
                return
            }
            Toast.makeText(this, "লোকেশন খোঁজা হচ্ছে। ফোনের Location চালু রাখো।", Toast.LENGTH_LONG).show()
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    saveDeviceLocation(location)
                    try { manager.removeUpdates(this) } catch (_: Exception) {}
                    Toast.makeText(this@MainActivity, "তোমার এলাকার লোকেশন সেট হয়েছে", Toast.LENGTH_LONG).show()
                }
            }
            val provider = if (manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) LocationManager.NETWORK_PROVIDER else LocationManager.GPS_PROVIDER
            manager.requestLocationUpdates(provider, 0L, 0f, listener)
        } catch (_: SecurityException) {
            Toast.makeText(this, "লোকেশন অনুমতি প্রয়োজন", Toast.LENGTH_LONG).show()
        } catch (_: Exception) {
            Toast.makeText(this, "লোকেশন পাওয়া যায়নি। ফোনের Location চালু করো।", Toast.LENGTH_LONG).show()
        }
    }

    private fun saveDeviceLocation(location: Location) {
        prefs.edit().putString("latitude", location.latitude.toString())
            .putString("longitude", location.longitude.toString())
            .putBoolean("use_device_location", true)
            .putLong("weather_fetch_time", 0L).apply()
        sendBroadcast(Intent(TimeWallpaperService.ACTION_REFRESH).setPackage(packageName))
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == locationPermissionRequest && grantResults.any { it == PackageManager.PERMISSION_GRANTED }) readDeviceLocation()
        else if (requestCode == locationPermissionRequest) Toast.makeText(this, "অনুমতি না দিলে ঢাকার আবহাওয়া ব্যবহার হবে", Toast.LENGTH_LONG).show()
    }

    private fun chooseTime(key: String, view: TextView) {
        val old = prefs.getString("time_$key", "08:00") ?: "08:00"
        val parts = old.split(":")
        TimePickerDialog(this, { _, h, m ->
            val value = "%02d:%02d".format(h, m)
            prefs.edit().putString("time_$key", value).apply()
            view.text = "সময়: $value"
            sendBroadcast(Intent(TimeWallpaperService.ACTION_REFRESH).setPackage(packageName))
        }, parts[0].toInt(), parts[1].toInt(), true).show()
    }

    private fun chooseImage(key: String) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        val code = requestCodes.entries.first { it.value == key }.key
        startActivityForResult(intent, code)
    }

    @Deprecated("Deprecated in Android, retained for broad device compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data?.data == null) return
        val key = requestCodes[requestCode] ?: return
        val uri: Uri = data.data!!
        try {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: Exception) {}
        prefs.edit().putString("image_$key", uri.toString()).apply()
        Toast.makeText(this, "ছবি যোগ হয়েছে", Toast.LENGTH_SHORT).show()
        sendBroadcast(Intent(TimeWallpaperService.ACTION_REFRESH).setPackage(packageName))
    }

    private fun matchWrap() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    )
    private data class Slot(val label: String, val key: String, val defaultTime: String, val start: Int, val end: Int)
}
