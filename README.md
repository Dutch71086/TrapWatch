# TrapWatch

TrapWatch is an Android app that shows community reports of speed traps, police radar, ALPR/Flock cameras, undercover cars and RF activity on a live map.

A phone cannot receive radar, laser, police radio or camera signals. So TrapWatch is a community report app, like Waze. People report what they see, and the map shows the reports.

## What the app does

- **SCAN**: reads GPS, RF state and saved reports, and updates the map every 500 ms.
- **MAP**: OpenStreetMap view with your position, a compass, and report dots with a letter for the type (S, R, A, U, C, F). Tap a dot to open a card with the type, distance, age and note. From the card you can route to it.
- **FLOCK**: Flock / ALPR camera viewer. Lists nearby license plate camera locations from FlockLocations.com (CC BY 4.0) and TrapWatch ALPR reports within 10 km, nearest first. Tap MAP on a row to set it as a destination. Shows locations only, not live video.
- **REPORT**: file a report at your position, with a type and a note.
- **RADIO**: play a scanner stream that you supply as a URL. The app pings you when the stream drops.
- **INFO**: app data, version, and help.

Other features: destination search, road route and detour from OSRM, new-report pop animation with a ring, and traffic alerts from live reports near your route.

## Shared backend

Reports are shared between phones through a Supabase project (hosted Postgres with a REST API). Each phone pulls new reports every 4 seconds and uploads its own reports. Accounts are optional: a user can sign in with email and password so their email shows on their reports. Reading and adding reports works without an account.

The database schema is a migration: `supabase/migrations/20261216100846_shared_reports.sql`. Set up the backend once:

1. Install the Supabase CLI, then sign in: `supabase login`.
2. Link your project: `supabase link --project-ref <your-project-ref>`.
3. Preview the change (no changes are made): `supabase db push --dry-run --remote`.
4. Apply it: `supabase db push --remote`.

```bash
supabase login
supabase link --project-ref <your-project-ref>
supabase db push --dry-run --remote
supabase db push --remote
```

You can also paste `supabase/migrations/20261216100846_shared_reports.sql` into the Supabase **SQL Editor** and run it there.

Build with these values in the environment, `-P` properties, or a git-ignored `.env.local` file:

```bash
export SUPABASE_URL="https://YOUR_PROJECT.supabase.co"
export SUPABASE_PUBLISHABLE_KEY="sb_publishable_..."
./gradlew assembleDebug
```

You can also use `SUPABASE_ANON_KEY` for the legacy anon key. If both values are unset, the app builds in local-only mode and does not sync.

For email sign-up, Supabase Auth must have the Email provider on (it is on by default). If email confirmation is on, the app asks the user to confirm by email before first sign-in. The `user_id` column links a report to the signed-in user; anonymous reports have no user id and no author.

## Build it

### Let a script get Java 17 for you

The setup script downloads JDK 17 (Eclipse Temurin) into `~/.jdks/temurin-17`, sets `JAVA_HOME`, and can run the build. You still need the Android SDK (below).

Linux and macOS:

```bash
source ./setup-java.sh          # download JDK 17 and set JAVA_HOME in this shell
./setup-java.sh --build         # download, then run ./gradlew assembleDebug
./setup-java.sh --install       # also save JAVA_HOME in ~/.bashrc or ~/.zshrc
```

Windows (PowerShell):

```powershell
.\setup-java.ps1                # download JDK 17 and set JAVA_HOME for your user
.\setup-java.ps1 -Build         # download, then run .\gradlew.bat assembleDebug
```

If you already have JDK 17 in `JAVA_HOME`, the script skips the download.

### By hand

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
- Reports are cached on the phone (`reports.json` in the app files folder) and shared through the Supabase backend. The publishable key is embedded in the APK; Row Level Security lets it read and add reports, but not change or delete them. Optional sign-in uses Supabase Auth email and password; the session token is stored in the app's private preferences.
- Map tiles and place search use OpenStreetMap and Nominatim. Routes use the public OSRM demo server. The FLOCK tab uses the public FlockLocations.com camera API (data licensed CC BY 4.0, coverage is not complete). These are free services with limits.
- The app does not read radar, laser, camera or police radio signals, and it cannot do that. Flock camera video and plate reads are not public, so the FLOCK tab shows camera locations only.

## Code

Java only, framework views, no AndroidX. Main files:

- `app/src/main/java/com/trapwatch/MainActivity.java` - 6 tabs, timer, overlay cards
- `app/src/main/java/com/trapwatch/MapScreen.java` - tiles, markers, pop, selection, route
- `app/src/main/java/com/trapwatch/FlockScreen.java` - Flock / ALPR camera viewer
- `app/src/main/java/com/trapwatch/ReportScreen.java` - file a report
- `app/src/main/java/com/trapwatch/RadioScreen.java` - stream player
- `app/src/main/java/com/trapwatch/Store.java` - JSON report store and merge of remote reports
- `app/src/main/java/com/trapwatch/Sync.java` - Supabase REST sync (push and pull)
- `app/src/main/java/com/trapwatch/Auth.java` - optional Supabase Auth (email and password)
- `supabase/migrations/` - database changes; `supabase/config.jsonc` - Supabase settings
- `app/src/main/java/com/trapwatch/Geo.java`, `Router.java` - place search, routes
- `setup-java.sh`, `setup-java.ps1` - download JDK 17 and set `JAVA_HOME`
