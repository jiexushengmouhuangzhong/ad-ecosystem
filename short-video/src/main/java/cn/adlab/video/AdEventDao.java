package cn.adlab.video;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class AdEventDao {
  private final JdbcClient jdbc;

  AdEventDao(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  void saveDelivery(String deliveryId, UUID viewerId, String landingUrl) {
    jdbc.sql(
            "INSERT INTO video_delivery (delivery_id,viewer_id,landing_url) VALUES (:deliveryId,:viewerId,:landingUrl) ON"
                + " CONFLICT DO NOTHING")
        .param("deliveryId", deliveryId)
        .param("viewerId", viewerId)
        .param("landingUrl", landingUrl)
        .update();
  }

  Optional<String> landing(String deliveryId, UUID viewerId) {
    return jdbc.sql("""
        SELECT landing_url FROM video_delivery WHERE delivery_id=:deliveryId AND viewer_id=:viewerId
          AND issued_at>=now()-interval '30 minutes' AND landing_url IS NOT NULL
        """).param("deliveryId", deliveryId).param("viewerId", viewerId).query(String.class).optional();
  }

  boolean ownedDelivery(String deliveryId, UUID viewerId) {
    return jdbc.sql(
            """
SELECT EXISTS(SELECT 1 FROM video_delivery WHERE delivery_id=:deliveryId AND viewer_id=:viewerId
    AND issued_at >= now() - interval '30 minutes')
""")
        .param("deliveryId", deliveryId)
        .param("viewerId", viewerId)
        .query(Boolean.class)
        .single();
  }

  void enqueue(String deliveryId, String eventType) {
    jdbc.sql(
            """
INSERT INTO video_ad_event (delivery_id,event_type,occurred_at) VALUES (:deliveryId,:eventType,now())
ON CONFLICT (delivery_id,event_type) DO NOTHING
""")
        .param("deliveryId", deliveryId)
        .param("eventType", eventType)
        .update();
  }

  List<PendingEvent> claimDue() {
    return jdbc.sql(
            """
WITH ready AS (
    SELECT delivery_id,event_type FROM video_ad_event WHERE status='PENDING' AND next_attempt_at <= now()
    ORDER BY next_attempt_at LIMIT 4 FOR UPDATE SKIP LOCKED
)
UPDATE video_ad_event AS e SET attempts=e.attempts+1,next_attempt_at=now()+interval '30 seconds'
FROM ready WHERE e.delivery_id=ready.delivery_id AND e.event_type=ready.event_type
RETURNING e.delivery_id,e.event_type,e.occurred_at,e.attempts
""")
        .query(PendingEvent.class)
        .list();
  }

  void finish(PendingEvent event, String status) {
    jdbc.sql(
            """
UPDATE video_ad_event SET status=:status WHERE delivery_id=:deliveryId AND event_type=:eventType
AND status='PENDING' AND attempts=:attempts
""")
        .param("status", status)
        .param("deliveryId", event.deliveryId())
        .param("eventType", event.eventType())
        .param("attempts", event.attempts())
        .update();
  }

  void retryLater(PendingEvent event) {
    int delaySeconds = Math.min(300, 1 << Math.min(8, event.attempts()));
    jdbc.sql(
            """
UPDATE video_ad_event SET next_attempt_at=now()+(:delaySeconds * interval '1 second')
WHERE delivery_id=:deliveryId AND event_type=:eventType AND status='PENDING' AND attempts=:attempts
""")
        .param("delaySeconds", delaySeconds)
        .param("deliveryId", event.deliveryId())
        .param("eventType", event.eventType())
        .param("attempts", event.attempts())
        .update();
  }

  record PendingEvent(
      String deliveryId, String eventType, OffsetDateTime occurredAt, int attempts) {}
}
