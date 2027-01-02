"""Run the shipped JAR using invented GTFS and placeholder graph components only."""
import hashlib
from pathlib import Path
import sqlite3
import subprocess
import tempfile
from zipfile import ZipFile

JAR = Path(__file__).resolve().parents[1] / "target" / "pocketil-transit-tool.jar"
GRAPH = "nodes edges properties location_index geometry edgekv_keys edgekv_vals nodes_ch_foot shortcuts_foot"
FEED = {
    "stops": "stop_id,stop_name,stop_lat,stop_lon\nA,א,32,34.00079\nB,ב,32,34.00201\n",
    "routes": "route_id,agency_id,route_short_name,route_type\nR,O,5,3\n",
    "trips": "route_id,service_id,trip_id,shape_id,direction_id\nR,S,T,P,0\n",
    "shapes": "shape_id,shape_pt_lat,shape_pt_lon,shape_pt_sequence\nP,32,34,1\nP,32.001,34.001,2\n",
    "stop_times": "trip_id,arrival_time,departure_time,stop_id,stop_sequence\n"
                  "T,23:57:00,23:57:00,A,1\nT,24:05:00,24:05:00,B,2\n",
    "calendar": "service_id,monday,tuesday,wednesday,thursday,friday,saturday,sunday,start_date,end_date\n"
                "S,1,1,1,1,1,1,1,20261228,20270103\n",
    "calendar_dates": "service_id,date,exception_type\nS,20261228,2\nS,20261231,2\n"
                      "S,20270104,1\nS,20270102,1\n",
}


def main():
    # Check the actual shaded artifact, including upstream license texts.
    with ZipFile(JAR) as jar:
        for name in ("fonts/OFL-Heebo.txt", "META-INF/maven/org.xerial/sqlite-jdbc/LICENSE",
                     "META-INF/maven/org.xerial/sqlite-jdbc/LICENSE.zentus"):
            assert jar.read(name).strip(), name
    with tempfile.TemporaryDirectory() as tmp:
        home = Path(tmp)
        out = home / "out with spaces"
        out.mkdir()
        sentinel = out / "timetable.sqlite"
        sentinel.write_text("leave me alone")
        with ZipFile(home / "feed.zip", "w") as feed:
            for name, data in FEED.items():
                feed.writestr(name + ".txt", data)
        with ZipFile(home / "foot.zip", "w") as graph:
            for name in GRAPH.split():
                graph.writestr("foot/" + name, "fixture")
        command = ["java", "-Djava.awt.headless=true", "-jar", str(JAR)]
        cli = command + ["--cli", str(out), "--feed", "feed.zip", "--foot", "foot.zip"]
        subprocess.run(cli, cwd=home, check=True)
        export = out / "pocketil-transit-pack.zip"
        with ZipFile(export) as archive:
            lines = archive.read("generation.manifest").decode("ascii").splitlines()
            assert lines[2] == "coverage 2026-12-28 2027-01-04"
            assert lines[4:] == sorted(lines[4:])
            for row in lines[4:]:
                _, name, size, digest = row.split()
                data = archive.read(name)
                assert len(data) == int(size) and hashlib.sha256(data).hexdigest() == digest
            database = sqlite3.connect(archive.extract("timetable.sqlite", home))
            try:
                # This pair is under 120 m yet two old longitude cells apart.
                assert database.execute("SELECT count(*) FROM transfers").fetchone() == (2,)
                days = dict(database.execute("SELECT day, service FROM date_service"))
                assert len(days) == 6 and days["2027-01-04"] == "S"
                assert "2026-12-28" not in days and "2026-12-31" not in days
                assert not database.execute("SELECT 1 FROM regular_dates WHERE day='2027-01-04'").fetchall()
                assert database.execute("SELECT last_arrival FROM trips").fetchone() == (86700,)
            finally:
                database.close()
        delta = cli[:-2] + ["--base", str(export)]
        subprocess.run(delta, cwd=home, check=True)
        update = out / "pocketil-transit-schedule.zip"
        with ZipFile(update) as archive, ZipFile(export) as full:
            assert set(archive.namelist()) == {"schedule-only", "timetable.sqlite", "fares.pifr",
                                                "geometry.bin", "generation.manifest"}
            def graph_rows(z):
                return [line for line in z.read("generation.manifest").splitlines() if b"file foot/" in line]
            assert graph_rows(archive) == graph_rows(full) and len(graph_rows(full)) == 9
        assert subprocess.run(delta[:-1] + [str(update)], cwd=home, capture_output=True).returncode != 0
        # Quiet Sundays at the coverage edge must not be treated as expired.
        with ZipFile(home / "feed.zip", "w") as feed:
            for name, data in FEED.items():
                if name == "calendar_dates":
                    continue
                if name == "calendar":
                    data = data.replace(",1,20261228", ",0,20261228")
                feed.writestr(name + ".txt", data)
        subprocess.run(cli[:1] + ["-Duser.language=th", "-Duser.country=TH",
                                    "-Duser.timezone=Pacific/Honolulu"] + cli[1:], cwd=home, check=True)
        with ZipFile(export) as archive:
            assert archive.read("generation.manifest").splitlines()[2] == b"coverage 2026-12-28 2027-01-03"
        original = export.read_bytes()
        for bad in ("S,20270230,2", "S,20270103,1\nS,20270103,2", "S,20270103,7"):
            with ZipFile(home / "feed.zip", "w") as feed:
                for name, data in FEED.items():
                    if name == "calendar_dates":
                        data = "service_id,date,exception_type\n" + bad + "\n"
                    feed.writestr(name + ".txt", data)
            assert subprocess.run(cli, cwd=home, capture_output=True).returncode != 0
            assert export.read_bytes() == original
        with ZipFile(home / "feed.zip", "w") as feed:
            for name, data in FEED.items():
                feed.writestr(name + ".txt", data)
        with ZipFile(home / "foot.zip", "w") as graph:
            graph.writestr("nodes", "partial")
        assert subprocess.run(cli, cwd=home, capture_output=True).returncode != 0
        assert export.read_bytes() == original
        assert sentinel.read_text() == "leave me alone"
        assert not list(out.glob("*.part"))
        with ZipFile(JAR) as jar:
            for face in ("regular", "medium", "bold"):
                assert jar.getinfo("fonts/heebo_" + face + ".ttf").file_size > 0
        subprocess.run(command + ["--screenshot", "window.png"], cwd=home, check=True)
        assert (home / "window.png").stat().st_size > 0


if __name__ == "__main__":
    main()
