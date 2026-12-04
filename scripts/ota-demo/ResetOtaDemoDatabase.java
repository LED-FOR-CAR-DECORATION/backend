import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * Resets one LED model's firmware data in the DEV database to the start of the OTA demo:
 * only the "before" release is left, ACTIVE; devices recorded on a deleted release are moved to it.
 *
 * Run through reset-ota-demo.ps1, which passes the connection through environment variables
 * (DEMO_DB_URL, DEMO_DB_USERNAME, DEMO_DB_PASSWORD) so credentials never appear on a command line.
 *
 * Usage: java -cp postgresql.jar ResetOtaDemoDatabase.java <modelId> <beforeVersion> [--apply]
 * Without --apply nothing is changed; the planned changes are printed.
 */
public class ResetOtaDemoDatabase {

    record Release(long id, String version, String status) {
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 2) {
            System.err.println("Usage: ResetOtaDemoDatabase <modelId> <beforeVersion> [--apply]");
            System.exit(2);
        }
        long modelId = Long.parseLong(args[0]);
        String beforeVersion = args[1].trim();
        boolean apply = args.length > 2 && "--apply".equals(args[2]);

        String url = System.getenv("DEMO_DB_URL");
        if (url == null || url.isBlank()) {
            fail("DEMO_DB_URL is not set.");
        }
        try (Connection db = DriverManager.getConnection(url, System.getenv("DEMO_DB_USERNAME"), System.getenv("DEMO_DB_PASSWORD"))) {
            db.setAutoCommit(false);
            run(db, modelId, beforeVersion, apply);
        }
    }

    private static void run(Connection db, long modelId, String beforeVersion, boolean apply) throws SQLException {
        String modelName = queryString(db, "SELECT model_name FROM led_model WHERE model_id = ?", modelId);
        if (modelName == null) {
            fail("LED model " + modelId + " does not exist.");
        }

        List<Release> releases = new ArrayList<>();
        try (PreparedStatement st = db.prepareStatement(
                "SELECT firmware_id, version, status FROM firmware_version WHERE model_id = ? ORDER BY uploaded_at")) {
            st.setLong(1, modelId);
            try (ResultSet rs = st.executeQuery()) {
                while (rs.next()) {
                    releases.add(new Release(rs.getLong(1), rs.getString(2), rs.getString(3)));
                }
            }
        }
        Release before = releases.stream().filter(r -> r.version().equals(beforeVersion)).findFirst().orElse(null);
        if (before == null) {
            fail("Model " + modelId + " has no release " + beforeVersion
                    + ". Upload the \"before\" firmware once with that version, then reset.");
        }
        List<Release> toDelete = releases.stream().filter(r -> r.id() != before.id()).toList();
        List<Long> allIds = releases.stream().map(Release::id).toList();

        System.out.println("Model " + modelId + " (" + modelName + ")");
        System.out.println("  keep    " + before.version() + " [id " + before.id() + ", " + before.status() + "] -> ACTIVE");
        if (toDelete.isEmpty()) {
            System.out.println("  delete  (nothing)");
        }
        for (Release release : toDelete) {
            System.out.println("  delete  " + release.version() + " [id " + release.id() + ", " + release.status() + "]");
        }

        List<Long> deleteIds = toDelete.stream().map(Release::id).toList();
        if (!apply) {
            long sessions = countIn(db, "SELECT COUNT(*) FROM firmware_ota_session WHERE firmware_id IN (%s)", allIds);
            long devices = deleteIds.isEmpty() ? 0
                    : countIn(db, "SELECT COUNT(*) FROM led_instance WHERE current_firmware_id IN (%s)", deleteIds);
            System.out.println("  OTA sessions to delete: " + sessions);
            System.out.println("  devices recorded on a deleted release, moved to " + before.version() + ": " + devices);
            System.out.println("Dry run: nothing changed.");
            db.rollback();
            return;
        }

        try {
            int sessions = updateIn(db, "DELETE FROM firmware_ota_session WHERE firmware_id IN (%s)", allIds);
            // Only devices that recorded a release being deleted (the demo device); other units of the model are untouched.
            int devices = deleteIds.isEmpty() ? 0 : updateIn(db,
                    "UPDATE led_instance SET current_firmware_id = " + before.id()
                            + ", firmware_updated_at = now() WHERE current_firmware_id IN (%s)", deleteIds);
            int deleted = deleteIds.isEmpty() ? 0 : updateIn(db, "DELETE FROM firmware_version WHERE firmware_id IN (%s)", deleteIds);
            update(db, """
                    UPDATE firmware_version
                       SET status = 'ACTIVE', deprecated_at = NULL, deprecated_by_employee_id = NULL,
                           deprecation_reason = NULL, updated_at = now()
                     WHERE firmware_id = ?""", before.id());
            db.commit();
            System.out.println("Done: deleted " + deleted + " release(s) and " + sessions + " OTA session(s); "
                    + before.version() + " is ACTIVE; " + devices + " device(s) moved to it.");
        } catch (SQLException ex) {
            db.rollback();
            throw ex;
        }
    }

    private static String queryString(Connection db, String sql, long param) throws SQLException {
        try (PreparedStatement st = db.prepareStatement(sql)) {
            st.setLong(1, param);
            try (ResultSet rs = st.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    private static int update(Connection db, String sql, long... params) throws SQLException {
        try (PreparedStatement st = db.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                st.setLong(i + 1, params[i]);
            }
            return st.executeUpdate();
        }
    }

    private static long countIn(Connection db, String sqlTemplate, List<Long> ids) throws SQLException {
        try (PreparedStatement st = prepareIn(db, sqlTemplate, ids); ResultSet rs = st.executeQuery()) {
            return rs.next() ? rs.getLong(1) : 0;
        }
    }

    private static int updateIn(Connection db, String sqlTemplate, List<Long> ids) throws SQLException {
        try (PreparedStatement st = prepareIn(db, sqlTemplate, ids)) {
            return st.executeUpdate();
        }
    }

    /** Builds "... IN (?, ?, ...)" with one placeholder per id (never empty: ids always contain the kept release). */
    private static PreparedStatement prepareIn(Connection db, String sqlTemplate, List<Long> ids) throws SQLException {
        String placeholders = String.join(", ", ids.stream().map(id -> "?").toList());
        PreparedStatement st = db.prepareStatement(String.format(sqlTemplate, placeholders));
        for (int i = 0; i < ids.size(); i++) {
            st.setLong(i + 1, ids.get(i));
        }
        return st;
    }

    private static void fail(String message) {
        System.err.println("ERROR: " + message);
        System.exit(1);
    }
}
