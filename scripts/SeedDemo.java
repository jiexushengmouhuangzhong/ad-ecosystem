import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;

class SeedDemo {
    public static void main(String[] args) throws Exception {
        String url = "jdbc:postgresql://127.0.0.1:55482/ad_platform_db?connectTimeout=5";
        try (var connection = DriverManager.getConnection(url, "site_app", System.getenv("ADLAB_DEMO_DB_PASSWORD"));
             var statement = connection.createStatement()) {
            connection.setAutoCommit(false);
            statement.execute(Files.readString(Path.of(args[0])));
            connection.commit();
            try (var totals = statement.executeQuery("""
                SELECT (SELECT count(DISTINCT browse_key) FROM browse_event WHERE starts_with(event_id,'demo-13-')) AS visitors,
                       (SELECT count(*) FROM browse_event WHERE starts_with(event_id,'demo-13-')) AS views,
                       (SELECT count(*) FROM campaign WHERE starts_with(submission_id,'demo-13-')) AS campaigns,
                       count(*) FILTER (WHERE e.event_type='IMPRESSION') AS impressions,
                       count(*) FILTER (WHERE e.event_type='CLICK') AS clicks,
                       count(a.arrived_at) AS arrivals
                FROM delivery d JOIN ad_event e ON e.delivery_id=d.id
                LEFT JOIN ad_click_arrival a ON a.delivery_id=d.id AND e.event_type='CLICK'
                WHERE starts_with(d.id::text,'13000000-0020-')
                """)) {
                totals.next();
                System.out.printf("Demo: %d visitors, %d views, %d campaigns. Bottle: %d impressions, %d clicks, %d arrivals.%n",
                        totals.getLong("visitors"), totals.getLong("views"), totals.getLong("campaigns"),
                        totals.getLong("impressions"), totals.getLong("clicks"), totals.getLong("arrivals"));
            }
        }
    }
}
