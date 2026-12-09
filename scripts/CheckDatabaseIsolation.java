import java.sql.DriverManager;
import java.sql.SQLException;

class CheckDatabaseIsolation {
  public static void main(String[] args) throws Exception {
    String[] sites = {"shop", "ad-platform", "news", "short-video"};
    String[] databases = {"shop_db", "ad_platform_db", "news_db", "video_db"};
    for (int destination = 0; destination < sites.length; destination++) {
      String url = "jdbc:postgresql://127.0.0.1:" + (55481 + destination) + "/" + databases[destination];
      for (int origin = 0; origin < sites.length; origin++) {
        String password = System.getenv("ADLAB_CHECK_DB_" + origin);
        try (var connection = DriverManager.getConnection(url, "site_app", password)) {
          if (origin != destination) throw new IllegalStateException(sites[origin] + " accessed " + databases[destination]);
          try (var statement = connection.createStatement(); var result = statement.executeQuery("select current_database()")) {
            result.next();
            if (!result.getString(1).equals(databases[destination])) throw new IllegalStateException("Wrong database");
          }
        } catch (SQLException e) {
          if (origin == destination || !e.getSQLState().equals("28P01")) throw e;
        }
      }
    }
    System.out.println("PASS 4 own-database logins and 12 rejected cross-site credential attempts");
  }
}
