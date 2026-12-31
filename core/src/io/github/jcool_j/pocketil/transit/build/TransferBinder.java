package io.github.jcool_j.pocketil.transit.build;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Directed transfer links between stops that are close enough to walk between.
 * The pack format keeps them in the timetable's {@code transfers} table: without
 * it the router can only continue a trip on the stop it alighted at, so almost
 * every real journey across two lines is unreachable.
 *
 * The ministry feed has no transfers.txt, so the links are derived here, from the
 * stops the build already wrote. The walking time is estimated from the distance
 * between the two stops at a walking speed with a detour allowance, which keeps a
 * link from being optimistic enough to plan a change the rider cannot make. The
 * tools carry no routing graph, and a link only ever spans a couple of minutes of
 * walking, so the estimate is what the pack can honestly offer here.
 */
public final class TransferBinder {

    /** Stops further apart than this are not transfer candidates. */
    private static final double RADIUS_METERS = 120.0;
    /** Roughly the radius, in degrees, for the grid that keeps the search local. */
    private static final double CELL_DEGREES = 0.0012;
    private static final int MAX_LINKS = 1_500_000;
    private static final int MAX_SECONDS = 7200;
    /** Walking pace over a short hop, and the allowance for going round a block. */
    private static final double WALK_SPEED = 1.1;
    private static final double DETOUR = 1.25;
    private static final int MIN_SECONDS = 20;

    private TransferBinder() {
    }

    /**
     * Writes the table, or leaves a usable one alone. Safe to run again after an
     * interrupted build: a table that is missing, empty or out of range is
     * replaced in one transaction.
     *
     * @return the number of links written, or 0 when the table was already good.
     */
    public static int bind(TransitPackBuilder.Db db, TransitPackBuilder.Progress progress) throws Exception {
        if (complete(db) != null) {
            say(progress, "קישורי ההליכה בין תחנות קיימים");
            return 0;
        }
        List<double[]> stops = new ArrayList<>();
        TransitPackBuilder.Rows rows = db.query("SELECT lat,lon FROM stops ORDER BY id");
        try {
            while (rows.next()) {
                stops.add(new double[]{rows.getDouble(0), rows.getDouble(1)});
            }
        } finally {
            rows.close();
        }
        int count = stops.size();
        if (count == 0) throw new IllegalStateException("the timetable has no stops to link");
        say(progress, "מחשב קישורי הליכה בין " + count + " תחנות");

        Map<Long, List<Integer>> grid = new HashMap<>(count * 2);
        for (int stop = 0; stop < count; stop++) {
            long key = cellKey(stops.get(stop)[0], stops.get(stop)[1]);
            List<Integer> bucket = grid.get(key);
            if (bucket == null) {
                bucket = new ArrayList<>(4);
                grid.put(key, bucket);
            }
            bucket.add(stop);
        }

        List<long[]> links = new ArrayList<>(count * 3);
        int checked = 0;
        for (int a = 0; a < count; a++) {
            if (links.size() >= MAX_LINKS) break;
            checked++;
            if (checked % 5000 == 0) say(progress, "מחשב קישורי הליכה " + (checked * 100L / count) + "%");
            double latA = stops.get(a)[0];
            double lonA = stops.get(a)[1];
            long cellLat = (long) (latA / CELL_DEGREES);
            long cellLon = (long) (lonA / CELL_DEGREES);
            for (long dLat = -1; dLat <= 1; dLat++) {
                for (long dLon = -1; dLon <= 1; dLon++) {
                    List<Integer> neighbours = grid.get(cellKey(cellLat + dLat, cellLon + dLon));
                    if (neighbours == null) continue;
                    for (int b : neighbours) {
                        if (b <= a) continue;
                        double metres = metres(latA, lonA, stops.get(b)[0], stops.get(b)[1]);
                        if (metres > RADIUS_METERS) continue;
                        long seconds = Math.round(metres * DETOUR / WALK_SPEED);
                        if (seconds < MIN_SECONDS) seconds = MIN_SECONDS;
                        if (seconds > MAX_SECONDS) continue;
                        links.add(new long[]{a, b, seconds});
                        links.add(new long[]{b, a, seconds});
                    }
                }
            }
        }
        links.sort((x, y) -> x[0] != y[0] ? Long.compare(x[0], y[0]) : Long.compare(x[1], y[1]));

        db.begin();
        try {
            db.exec("CREATE TABLE IF NOT EXISTS transfers(src INTEGER,dst INTEGER,seconds INTEGER,PRIMARY KEY(src,dst)) WITHOUT ROWID");
            // Any earlier, unusable table is replaced inside this same transaction.
            db.exec("DELETE FROM transfers");
            TransitPackBuilder.Stmt statement = db.prepare("INSERT INTO transfers VALUES(?,?,?)");
            for (long[] link : links) {
                statement.clear();
                statement.bindLong(1, link[0]);
                statement.bindLong(2, link[1]);
                statement.bindLong(3, link[2]);
                statement.execute();
            }
            db.markSuccess();
        } finally {
            db.commit();
        }
        say(progress, "נכתבו " + links.size() + " קישורי הליכה בין תחנות");
        return links.size();
    }

    /** The number of usable links, or null when the table is missing, empty or not
     * usable as it stands. A build interrupted at any point therefore just gets the
     * table rebuilt instead of failing on a half-written one. */
    private static Integer complete(TransitPackBuilder.Db db) throws Exception {
        long stops = count(db, "SELECT count(*) FROM stops");
        if (stops < 0) return null;
        long links = count(db, "SELECT count(*) FROM transfers");
        if (links <= 0) return null;
        long broken = count(db, "SELECT count(*) FROM transfers WHERE src NOT BETWEEN 0 AND " + (stops - 1)
                + " OR dst NOT BETWEEN 0 AND " + (stops - 1) + " OR src = dst"
                + " OR seconds NOT BETWEEN 1 AND " + MAX_SECONDS);
        if (broken < 0) return null;
        return broken == 0 ? Integer.valueOf((int) Math.min(links, Integer.MAX_VALUE)) : null;
    }

    /** One number from the timetable, or -1 when the query cannot run at all. */
    private static long count(TransitPackBuilder.Db db, String sql) throws Exception {
        TransitPackBuilder.Rows rows;
        try {
            rows = db.query(sql);
        } catch (Exception missing) {
            return -1;
        }
        try {
            return rows.next() ? rows.getLong(0) : -1;
        } catch (Exception unreadable) {
            return -1;
        } finally {
            rows.close();
        }
    }

    private static long cellKey(double lat, double lon) {
        return cellKey((long) (lat / CELL_DEGREES), (long) (lon / CELL_DEGREES));
    }

    private static long cellKey(long latCell, long lonCell) {
        return latCell * 1_000_003L + lonCell;
    }

    /** Flat-earth distance; over a 120 m radius the error is negligible. */
    private static double metres(double latA, double lonA, double latB, double lonB) {
        double north = (latB - latA) * 111_320.0;
        double east = (lonB - lonA) * 111_320.0 * Math.cos(Math.toRadians((latA + latB) / 2));
        return Math.sqrt(north * north + east * east);
    }

    private static void say(TransitPackBuilder.Progress progress, String text) {
        if (progress != null) progress.status(text);
    }
}
