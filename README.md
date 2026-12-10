# TrapWatch

TrapWatch is an Android app that shows community reports of speed traps, police radar, ALPR/Flock cameras, undercover cars and RF activity on a live map.

A phone cannot receive radar, laser, police radio or camera signals. So TrapWatch is a community report app, like Waze. People report what they see, and the map shows the reports.

## What the app does

- **SCAN**: reads GPS, RF state and saved reports, and updates the map every 500 ms.
- **MAP**: OpenStreetMap view with your position, a compass, and report dots with a letter for the type (S, R, A, U, C, F). Tap a dot to open a card with the type, distance, age and note. From the card you can route to it.
- **REPORT**: file a report at your position, with a type and a note.
- **RADIO**: play a scanner stream that you supply as a URL. The app pings you when the stream drops.
- **INFO**: app data, version, and help.

Other features: destination search, road route and detour from OSRM, new-report pop animation with a ring, and traffic alerts from live reports near your route.

## Build it

You need:

1. **JDK 17** - https://adoptium.net/temurin/releases/?version=17
2. **Android SDK**, platform 34 and build-tools 34.0.0 - https://developer.android.com/studio#command-line-tools-only
   Android Studio also works: https://developer.android.com/studio

Then:

```bash
git clone https://github.com/Dutch71086/TrapWatch.git
cd TrapWatch

# Point the build at your SDK (this file is not in the repo)
echo "sdk.dir=$HOME/Android/Sdk" > local.properties

./gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

The Gradle wrapper (`./gradlew`) downloads Gradle 8.7 for you. The build uses the Android Gradle plugin 8.4.2.

## Install it

Use the APK from the `dist/` folder, or build your own:

```bash
adb install -r dist/TrapWatch-1.6-debug.apk
adb shell pm grant com.trapwatch.debug android.permission.ACCESS_FINE_LOCATION
adb shell pm grant com.trapwatch.debug android.permission.READ_PHONE_STATE
```

Download link for the phone: https://github.com/Dutch71086/TrapWatch/raw/main/dist/TrapWatch-1.6-debug.apk

## Notes

- This is a debug build. It is signed with the debug key, so it is not ready for the Play Store.
- Reports are stored on the phone only (`reports.json` in the app files folder). There is no server, so two phones do not share reports yet.
- Map tiles and place search use OpenStreetMap and Nominatim. Routes use the public OSRM demo server. These are free services with limits.
- The app does not read radar, laser, camera or police radio signals, and it cannot do that.

## Code

Java only, framework views, no AndroidX. Main files:

- `app/src/main/java/com/trapwatch/MainActivity.java` - 5 tabs, timer, overlay cards
- `app/src/main/java/com/trapwatch/MapScreen.java` - tiles, markers, pop, selection, route
- `app/src/main/java/com/trapwatch/ReportScreen.java` - file a report
- `app/src/main/java/com/trapwatch/RadioScreen.java` - stream player
- `app/src/main/java/com/trapwatch/Store.java` - JSON report store
- `app/src/main/java/com/trapwatch/Geo.java`, `Router.java` - place search, routes
