package io.github.jcool_j.pocketil.transit.build;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;

/** Host-side SQLite backend so the same PackBuilder code can be checked against the pipeline. */
public final class JdbcDb implements TransitPackBuilder.Db {
    private final Connection c;

    public JdbcDb(Connection c) {
        this.c = c;
    }

    public void exec(String sql) throws Exception {
        try (Statement s = c.createStatement()) {
            s.execute(sql);
        }
    }

    public TransitPackBuilder.Stmt prepare(String sql) throws Exception {
        return new JdbcStmt(c.prepareStatement(sql));
    }

    public TransitPackBuilder.Rows query(String sql) throws Exception {
        final Statement s = c.createStatement();
        final ResultSet rs = s.executeQuery(sql);
        return new TransitPackBuilder.Rows() {
            public boolean next() throws Exception { return rs.next(); }
            // The builder addresses columns from 0, as Android's Cursor does; JDBC
            // counts from 1. Without this the desktop build died in the transfer-link
            // step with "Invalid column index".
            public double getDouble(int column) throws Exception { return rs.getDouble(column + 1); }
            public long getLong(int column) throws Exception { return rs.getLong(column + 1); }
            public void close() throws Exception {
                rs.close();
                s.close();
            }
        };
    }

    public void begin() {
    }

    public void markSuccess() {
    }

    public void commit() throws Exception {
        c.commit();
    }

    public String integrityCheck() throws Exception {
        try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery("PRAGMA integrity_check")) {
            return rs.next() ? rs.getString(1) : "?";
        }
    }

    public void close() throws Exception {
        c.close();
    }

    private static final class JdbcStmt implements TransitPackBuilder.Stmt {
        private final PreparedStatement ps;

        JdbcStmt(PreparedStatement ps) {
            this.ps = ps;
        }

        public void bindLong(int i, long v) throws Exception {
            ps.setLong(i, v);
        }

        public void bindString(int i, String v) throws Exception {
            ps.setString(i, v);
        }

        public void bindDouble(int i, double v) throws Exception {
            ps.setDouble(i, v);
        }

        public void bindBlob(int i, byte[] v) throws Exception {
            ps.setBytes(i, v);
        }

        public void bindNull(int i) throws Exception {
            ps.setNull(i, java.sql.Types.NULL);
        }

        public void execute() throws Exception {
            ps.executeUpdate();
        }

        public void clear() throws Exception {
            ps.clearParameters();
        }
    }
}
