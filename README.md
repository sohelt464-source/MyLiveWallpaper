# My Live Wallpaper (Android 16)

A native Android live wallpaper project. It uses the phone's local clock and Dhaka, Bangladesh coordinates by default to calculate sunrise/sunset and animate the sun. The moon's illuminated shape is estimated from the lunar cycle.

## Live weather integration

The wallpaper fetches current weather from Open-Meteo for Dhaka (23.8103, 90.4125), with no API key. It refreshes about every 20 minutes while the wallpaper is visible and caches the last successful result so the wallpaper still works offline.

Weather fields used: cloud cover, precipitation, snowfall, WMO weather code, and wind speed. The scene responds with moving cloud layers, rain or snow particles, fog/haze for fog codes, and a darker storm atmosphere for thunderstorm codes. Weather overlays also appear over the user's selected morning/noon/evening/night photos. Actual sun position follows the calculated solar times; moon phase follows the date-based lunar cycle.

Note: Weather is real current weather for Dhaka, not a live camera feed. The drawn clouds/raindrops are visual representations of the reported conditions. GPS-based location selection and lightning animation are not included yet.

## Build APK

Upload the project contents to a GitHub repository and run the **Build My Live Wallpaper APK** workflow from the Actions tab. Download the `MyLiveWallpaper-debug` artifact from the successful workflow run. The ZIP is Android Studio/Gradle source, not an APK.


## Device location weather
The user taps the location button and grants Android location permission. The app stores latitude/longitude locally and uses Open-Meteo current weather for that location. If permission is denied or unavailable, Dhaka remains the default. Weather refreshes every 20 minutes while the wallpaper is visible.
