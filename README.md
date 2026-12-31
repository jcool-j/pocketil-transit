# pocketil-transit

Standalone tools that download and build the offline public-transit data for
[PocketIL](https://github.com/jcool-j/PocketIL), so the pack can be produced
outside the app and imported into it.

Two programs are built here:

- **Android app** (`android/`) - downloads the walking graph and the Ministry of
  Transport GTFS feed, builds the pack on the phone, and exports it as a file.
- **Windows tool** (`desktop/`) - does the same on a computer and writes the same
  file, for phones that should not spend the time or the battery on it.

Both write the pack that PocketIL imports from Settings.

## What it downloads

| part | source | hosted here? |
|---|---|---|
| walking graph (pedestrian routing) | OpenStreetMap extract via Geofabrik, built with GraphHopper | yes - OpenStreetMap data, ODbL |
| timetables, fares, line geometry | the Ministry of Transport GTFS feed (`gtfs.mot.gov.il`) | **no** - always fetched from the ministry and processed locally |

The ministry feed is never stored, rebuilt or redistributed by this project.
The walking graph is published as a release asset by `.github/workflows/foot-graph.yml`.

## Layout

- `core/` - the pack builder, plain Java, used by the Android app and verifiable
  on a desktop JVM against an independently written Python reference.
- `graph/` - builds the OpenStreetMap pedestrian graph with GraphHopper.
- `docs/FORMAT.md` - the pack format and its verification rules.
- `android/`, `desktop/` - the two programs (in progress).

## Licence

GPL-3.0. The walking graph is derived from OpenStreetMap data (ODbL); the
timetable data belongs to the Ministry of Transport.
