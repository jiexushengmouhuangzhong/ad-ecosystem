import java.sql.DriverManager;
import java.sql.SQLException;

class CheckFlywayDatabase {
  public static void main(String[] args) throws Exception {
    String db = args[2];
    if (!db.matches("check_[0-9a-f]{12}")) throw new IllegalArgumentException("Invalid temporary database name");
    String migrate = db + "_migrate";
    String app = db + "_app";
    String password = System.getenv("ADLAB_FLYWAY_TEST_PASSWORD");
    if (!password.matches("[0-9a-f]{32}")) throw new IllegalArgumentException("Invalid temporary password");
    String admin = System.getenv("ADLAB_FLYWAY_TEST_ADMIN");
    String origin = "jdbc:postgresql://127.0.0.1:" + Integer.parseInt(args[1]) + "/";
    if (args[0].equals("create")) {
      try (var connection = DriverManager.getConnection(origin + "postgres", "postgres", admin);
          var sql = connection.createStatement()) {
        sql.execute("CREATE DATABASE " + db);
        sql.execute("CREATE ROLE " + app + " LOGIN PASSWORD '" + password + "'");
        sql.execute("CREATE ROLE " + migrate + " LOGIN PASSWORD '" + password + "'");
        sql.execute("REVOKE ALL ON DATABASE " + db + " FROM PUBLIC");
        sql.execute("GRANT CONNECT ON DATABASE " + db + " TO " + app + "," + migrate);
      }
      try (var connection = DriverManager.getConnection(origin + db, "postgres", admin);
          var sql = connection.createStatement()) {
        sql.execute("ALTER SCHEMA public OWNER TO " + migrate);
        sql.execute("REVOKE ALL ON SCHEMA public FROM PUBLIC");
        sql.execute("GRANT USAGE ON SCHEMA public TO " + app);
        sql.execute("ALTER DEFAULT PRIVILEGES FOR ROLE " + migrate + " IN SCHEMA public GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO " + app);
        sql.execute("ALTER DEFAULT PRIVILEGES FOR ROLE " + migrate + " IN SCHEMA public GRANT USAGE, SELECT ON SEQUENCES TO " + app);
      }
    } else if (args[0].equals("check")) {
      int version = Integer.parseInt(args[3]);
      try (var connection = DriverManager.getConnection(origin + db, app, password);
          var sql = connection.createStatement();
          var result = sql.executeQuery("SELECT version FROM flyway_schema_history WHERE success AND version IS NOT NULL ORDER BY installed_rank")) {
        for (int expected = 1; expected <= version; expected++) {
          if (!result.next() || !Integer.toString(expected).equals(result.getString(1))) {
            throw new IllegalStateException("Flyway did not record V" + expected);
          }
        }
        try {
          sql.execute("CREATE TABLE permission_probe (id int)");
          throw new IllegalStateException("Run role can create tables");
        } catch (SQLException e) {
          if (!"42501".equals(e.getSQLState())) throw e;
        }
      }
    } else if (args[0].equals("cleanup")) {
      try (var connection = DriverManager.getConnection(origin + "postgres", "postgres", admin);
          var sql = connection.createStatement()) {
        sql.execute("DROP DATABASE IF EXISTS " + db);
        sql.execute("DROP ROLE IF EXISTS " + app);
        sql.execute("DROP ROLE IF EXISTS " + migrate);
      }
    } else throw new IllegalArgumentException("Unsupported check action");
  }
}
