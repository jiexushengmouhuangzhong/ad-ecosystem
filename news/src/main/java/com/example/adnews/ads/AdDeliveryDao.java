package com.example.adnews.ads;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class AdDeliveryDao {
  private final JdbcClient jdbc;

  public AdDeliveryDao(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public void remember(String articleSlug, AdCreative creative) {
    jdbc.sql(
            """
            INSERT INTO ad_deliveries (delivery_id, article_slug, landing_url)
            VALUES (:deliveryId, :slug, :landingUrl)
            ON CONFLICT (delivery_id) DO NOTHING
            """)
        .param("deliveryId", creative.deliveryId())
        .param("slug", articleSlug)
        .param("landingUrl", creative.landingUrl())
        .update();
  }

  public Optional<String> landingUrl(String deliveryId) {
    return jdbc.sql(
            "SELECT landing_url FROM ad_deliveries WHERE delivery_id = :deliveryId AND created_at >"
                + " now() - interval '30 minutes'")
        .param("deliveryId", deliveryId)
        .query(String.class)
        .optional();
  }

  public void enqueue(String deliveryId, AdEventType type) {
    jdbc.sql(
            """
            INSERT INTO ad_event_outbox (delivery_id, event_type)
            SELECT delivery_id, :eventType FROM ad_deliveries
            WHERE delivery_id = :deliveryId AND created_at > now() - interval '30 minutes'
            ON CONFLICT (delivery_id, event_type) DO NOTHING
            """)
        .param("deliveryId", deliveryId)
        .param("eventType", type.name())
        .update();
  }

  public List<AdEvent> claimDue() {
    return jdbc.sql(
            """
            WITH due AS (
                SELECT delivery_id, event_type
                FROM ad_event_outbox
                WHERE state = 'PENDING' AND next_attempt_at <= now()
                ORDER BY next_attempt_at, delivery_id, event_type
                LIMIT 12 FOR UPDATE SKIP LOCKED
            )
            UPDATE ad_event_outbox AS event
            SET attempts = event.attempts + 1, next_attempt_at = now() + interval '30 seconds'
            FROM due
            WHERE event.delivery_id = due.delivery_id AND event.event_type = due.event_type
            RETURNING event.delivery_id, event.event_type, event.occurred_at, event.attempts
            """)
        .query(
            (rs, row) ->
                new AdEvent(
                    rs.getString("delivery_id"),
                    AdEventType.valueOf(rs.getString("event_type")),
                    rs.getObject("occurred_at", OffsetDateTime.class).toInstant(),
                    rs.getInt("attempts")))
        .list();
  }

  public void finish(AdEvent event, String state, String result) {
    jdbc.sql(
            """
            UPDATE ad_event_outbox SET state = :state, result = :result
            WHERE delivery_id = :deliveryId AND event_type = :type AND attempts = :attempts
            """)
        .param("state", state)
        .param("result", result)
        .param("deliveryId", event.deliveryId())
        .param("type", event.eventType().name())
        .param("attempts", event.attempts())
        .update();
  }

  public void retry(AdEvent event, long seconds) {
    jdbc.sql(
            """
            UPDATE ad_event_outbox SET next_attempt_at = now() + make_interval(secs => :seconds)
            WHERE delivery_id = :deliveryId AND event_type = :type AND attempts = :attempts
            """)
        .param("seconds", seconds)
        .param("deliveryId", event.deliveryId())
        .param("type", event.eventType().name())
        .param("attempts", event.attempts())
        .update();
  }
}
