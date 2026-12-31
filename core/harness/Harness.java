package io.github.jcool_j.pocketil.transit.build;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;

public final class Harness {
    public static void main(String[] args) throws Exception {
        File zip = new File(args[0]);
        File dir = new File(args[1]);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IllegalStateException("cannot create " + dir);
        File timetable = new File(dir, "timetable.sqlite");
        if (timetable.exists() && !timetable.delete()) throw new IllegalStateException("cannot delete " + timetable);
        Class.forName("org.sqlite.JDBC");
        TransitPackBuilder.Pack p;
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + timetable.getAbsolutePath())) {
            c.setAutoCommit(false);
            p = TransitPackBuilder.build(zip, new JdbcDb(c), dir, s -> System.err.println("[status] " + s));
        }
        System.out.printf("integrity=%s%n", p.integrity);
        System.out.printf("trips=%d patterns=%d stopTimes=%d stops=%d routes=%d fares=%d dateService=%d regularDays=%d%n",
                p.trips, p.patterns, p.stopTimes, p.stops, p.routes, p.fares, p.dateService, p.regularDays);
        System.out.printf("coverage=%s..%s quarantined=%d tooShort=%d unknownTrip=%d badStop=%d badTime=%d badSeq=%d badOrder=%d%n",
                p.firstDay, p.lastDay, p.quarantined, p.tooShort, p.unknownTrip, p.badStop, p.badTime, p.badSeq, p.badOrder);
        System.out.printf("shapes=%d shapePoints=%d geometryBytes=%d fareRules=%d fareGroups=%d faresBytes=%d%n",
                p.shapes, p.shapePoints, p.geometryBytes, p.fareRules, p.fareGroups, p.faresBytes);
        System.out.printf("timing shapes=%.1fs small=%.1fs smallWrite=%.1fs parse=%.1fs index=%.1fs total=%.1fs%n",
                p.shapesSec, p.smallSec, p.writeSec, p.parseSec, p.indexSec, p.totalSec);
        System.out.printf("timetableBytes=%d%n", timetable.length());
    }
}
