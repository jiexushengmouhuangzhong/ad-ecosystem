import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.TimeUnit;

class LocalDatabase {
  public static void main(String[] args) throws Exception {
    String database = args[1];
    String password = System.getenv("ADLAB_LOCAL_DB_PASSWORD");
    if (!database.matches("[a-z_]+") || !password.matches("[a-zA-Z0-9]+")) {
      throw new IllegalArgumentException("Invalid local bootstrap inputs");
    }
    String url = "jdbc:postgresql://127.0.0.1:" + Integer.parseInt(args[0]) + "/postgres?connectTimeout=2";
    try (Connection connection = connectWhenReady(url);
        Statement statement = connection.createStatement()) {
      if (!exists(connection, "SELECT 1 FROM pg_roles WHERE rolname=?", "site_app")) {
        statement.execute("CREATE ROLE site_app LOGIN PASSWORD '" + password + "'");
      }
      if (!exists(connection, "SELECT 1 FROM pg_database WHERE datname=?", database)) {
        statement.execute("CREATE DATABASE " + database + " OWNER site_app");
        statement.execute("REVOKE CONNECT ON DATABASE " + database + " FROM PUBLIC");
      }
    }
  }

  private static Connection connectWhenReady(String url) throws SQLException, InterruptedException {
    String adminPassword = System.getenv("ADLAB_LOCAL_DB_ADMIN");
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(12);
    while (true) {
      try {
        return DriverManager.getConnection(url, "postgres", adminPassword);
      } catch (SQLException error) {
        if (!"57P03".equals(error.getSQLState()) && !"08001".equals(error.getSQLState())) throw error;
        if (System.nanoTime() >= deadline) throw error;
        Thread.sleep(350);
      }
    }
  }

  private static boolean exists(Connection connection, String sql, String key) throws SQLException {
    try (PreparedStatement statement = connection.prepareStatement(sql)) {
      statement.setString(1, key);
      try (var rows = statement.executeQuery()) { return rows.next(); }
    }
  }
}
