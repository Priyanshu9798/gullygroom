import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

/** Aggregate-only Development preflight. Never reads application row values. */
class NeonDevReadOnly {
    private static String required(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) throw new IllegalStateException(name + " is missing");
        return value;
    }

    private static void print(Connection connection, String label, String query) throws Exception {
        try (Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery(query)) {
            while (rows.next()) {
                StringBuilder line = new StringBuilder(label);
                for (int column = 1; column <= rows.getMetaData().getColumnCount(); column++) {
                    line.append(column == 1 ? " " : " | ").append(rows.getString(column));
                }
                System.out.println(line);
            }
        }
    }

    public static void main(String[] args) throws Exception {
        try (Connection connection = DriverManager.getConnection(
                required("FLYWAY_URL"), required("FLYWAY_USER"), required("FLYWAY_PASSWORD"))) {
            connection.setReadOnly(true);
            connection.setAutoCommit(false);
            print(connection, "identity", "select current_database(), current_setting('server_version')");
            print(connection, "role", "select rolcreatedb from pg_roles where rolname=current_user");
            print(connection, "name_taken", "select exists(select 1 from pg_database where datname='neondb_v59')");
            print(connection, "user_roles", "select role, count(*) from users group by role order by role");
            print(connection, "counts", """
                    select 'shops', count(*) from shops
                    union all select 'visits', count(*) from gg_visits
                    union all select 'payment_attempts', count(*) from visit_attempts
                    union all select 'refunds', count(*) from visit_refunds
                    union all select 'settlement_items', count(*) from settlement_items
                    union all select 'media_assets', count(*) from media_assets
                    union all select 'private_documents', count(*) from shop_documents
                    union all select 'staff_invitations', count(*) from staff_invitations
                    union all select 'refresh_sessions', count(*) from refresh_sessions
                    order by 1
                    """);
            print(connection, "flyway", "select version, checksum, success from flyway_schema_history order by installed_rank");
            connection.rollback();
        }
    }
}
