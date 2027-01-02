# PocketIL transit tools

בונים חבילת תחבורה ציבורית במכשיר או במחשב. מעבירים את קובץ ה־ZIP הסגור אל PocketIL ובוחרים **הגדרות ← ניווט ותחבורה ציבורית ← ייבוא חבילת תחבורה מקובץ**.

**Current downloads.** The [Android download](https://github.com/jcool-j/pocketil-transit/releases/download/tool-latest/pocketil-transit-tool.apk) and [desktop download](https://github.com/jcool-j/pocketil-transit/releases/download/tool-latest/pocketil-transit-tool.jar) in `tool-latest` are built from this source by the release workflow, signed with the dedicated helper key, and published only after the workflow checks that certificate (SHA-256 `42f26bf6d4567ecb9b264ce34e1017d9a06cb7701775ef27190e82b312a7f883`). Builds published before 2 January 2027 were debug-signed: save your ZIP, uninstall the old helper once, then install this one. PocketIL's own transit screens are not in a public release yet.

## Make a package

Both tools fetch the Ministry of Transport's daily GTFS directly over HTTPS and use an OpenStreetMap pedestrian graph. They produce one file, `pocketil-transit-pack.zip`. Keep it compressed for import. Use only packages you built or trust. The sorted manifest and SHA-256 digests check integrity and do not authenticate a publisher.

- **Android** — With Java 17, Android SDK 35 and Gradle 8.10.2, run `gradle -p android :app:assembleDebug` for local testing. In the app press **הורדה ובנייה**, wait for completion, then **שמירה להורדות**. Older Android versions open a file picker. Keep enough space for the downloads, temporary files and export. Retry after interruption. A completed export remains available when you reopen the app.
- **Windows, macOS and Linux** — Use Java 17 or newer. Run `mvn -f desktop/pom.xml package`, then `java -jar desktop/target/pocketil-transit-tool.jar`. Select **הורדה ובנייה** and choose a folder. **פתיחת החבילה** opens it. The same JAR works across platforms. Use `java -Dpocketil.dark=true -jar desktop/target/pocketil-transit-tool.jar` to force the dark palette.
- **Automation** — Run `java -jar pocketil-transit-tool.jar --cli "output folder"`. Optional `--feed local-gtfs.zip` and `--foot local-graph.zip` use files already on your computer. The ZIP is written **inside** the output folder. A failed build exits with an error and leaves the previous export intact. Run `python desktop/tests/smoke.py` after packaging for a network-free check with invented data.

If the official server refuses the download, the status identifies the failing stage. Try again later. The helpers never silently substitute sample data. Coverage comes from the file, usually about a month. The timetable includes nearby stop pairs. PocketIL checks candidate transfers on the installed walking graph. Mapped paths may be out of date.

## Smaller schedule updates

Keep a full ZIP for first installation and recovery. On Android, after a full build, select **עדכון לוחות זמנים בלבד**. On desktop select the folder with the previous full export and choose **לוחות זמנים בלבד**. The CLI equivalent is `java -jar pocketil-transit-tool.jar --cli "output folder" --base "full/pocketil-transit-pack.zip"`. You may add `--feed` for a local GTFS. The new file is `pocketil-transit-schedule.zip`. This mode skips the graph download. It uses the previous manifest to specify exactly which graph must be installed. For a new graph or a mismatch, build and import a full ZIP.

## Data and source

- [PocketIL](https://github.com/jcool-j/PocketIL) imports the ZIP locally. Timetables, fares and line geometry stay with the user. Do not upload the Ministry feed or a derived pack to this repository, releases, CI artifacts or issue reports. Redistribution permission remains unresolved.
- The walking graph is built from [OpenStreetMap contributors](https://www.openstreetmap.org/copyright) via Geofabrik under ODbL. The graph workflow is restricted to main.
- [Package format](docs/FORMAT.md) and shared Java builder in `core/`. GPL-3.0 for the code. Both interfaces use [Heebo under SIL OFL 1.1](shared/assets/fonts/OFL-Heebo.txt), copied from PocketIL's UI resources.
- The manual publication workflow runs only on main. It requires a dedicated helper signer and a matching public certificate digest. No debug APK can serve as its release input. Verify update compatibility with the previous helper before any approved publication.

The desktop JAR uses [Xerial SQLite JDBC](https://github.com/xerial/sqlite-jdbc) 3.54.1.0. The CLI smoke test checks its bundled license files and the Heebo notice in the packaged JAR. Android uses its own SQLite implementation. Keep real data out of reports, including screen captures and file paths. See the [PocketIL data and attribution review](https://github.com/jcool-j/PocketIL/blob/feature/transit-guidance-validation/docs/offline-sources.md) for the separate obligations on input data, graph files and distribution.

## Android upgrade limits

The helper uses a separate signing identity. An installation signed with the old debug key must be uninstalled before installing a helper signed with a different key. Save any needed ZIP to Downloads first. Uninstalling the helper clears its private workspace. Leave PocketIL itself installed.

מי שהתקין כלי עזר שנחתם במפתח בדיקה יצטרך לשמור את החבילה בתיקיית ההורדות ולהסיר את כלי העזר הישן לפני התקנת כלי שנחתם במפתח אחר. אין להסיר את PocketIL.

The isolated helper build reads only `TRANSIT_TOOL_KEYSTORE`, `TRANSIT_TOOL_KEYSTORE_PASSWORD`, `TRANSIT_TOOL_KEY_ALIAS` and `TRANSIT_TOOL_KEY_PASSWORD`. The manual workflow expects dedicated `TOOL_*` secrets and the public `TOOL_SIGNER_SHA256` certificate digest. The helper signer is provisioned with owner approval: the keystore and its passwords are backed up in the owner's Drive, and the digest above is the `TOOL_SIGNER_SHA256` variable the workflow checks. No signer is needed to run the debug checks.
