package com.example.adecosystem.shop;

import static com.example.adecosystem.shop.ShopModels.BrowseEvent;
import static com.example.adecosystem.shop.ShopModels.PendingEvent;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class BrowseOutboxDao {
    private final JdbcClient jdbc;

    BrowseOutboxDao(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    void enqueue(BrowseEvent event) {
        jdbc.sql("""
                INSERT INTO shop_browse_outbox (event_id, browse_key, product_id, topic_id, occurred_at)
                VALUES (:id, :browseKey, :product, :topic, :occurredAt)
                """).param("id", event.eventId()).param("browseKey", event.browseKey())
                .param("product", event.productId()).param("topic", event.topicId())
                .param("occurredAt", event.occurredAt().atOffset(ZoneOffset.UTC)).update();
    }

    List<PendingEvent> ready() {
        return jdbc.sql("""
                SELECT event_id, browse_key, product_id, topic_id, occurred_at, attempts
                FROM shop_browse_outbox
                WHERE sent_at IS NULL AND failed_at IS NULL AND next_attempt_at <= now()
                ORDER BY next_attempt_at, event_id
                LIMIT 20
                """).query((rs, rn) -> new PendingEvent(new BrowseEvent(rs.getObject("event_id", UUID.class),
                        rs.getObject("browse_key", UUID.class), rs.getString("product_id"), rs.getString("topic_id"),
                        rs.getObject("occurred_at", OffsetDateTime.class).toInstant()), rs.getInt("attempts"))).list();
    }

    void sent(UUID id) {
        jdbc.sql("UPDATE shop_browse_outbox SET sent_at = now() WHERE event_id = :id AND sent_at IS NULL")
                .param("id", id).update();
    }

    void retry(UUID id, int attempts) {
        int seconds = Math.min(60, 1 << Math.min(attempts, 6));
        jdbc.sql("""
                UPDATE shop_browse_outbox SET attempts = attempts + 1,
                    next_attempt_at = now() + :seconds * INTERVAL '1 second'
                WHERE event_id = :id AND sent_at IS NULL AND failed_at IS NULL
                """).param("id", id).param("seconds", seconds).update();
    }

    void rejected(UUID id) {
        jdbc.sql("""
                UPDATE shop_browse_outbox SET failed_at = now() WHERE event_id = :id AND sent_at IS NULL
                """).param("id", id).update();
    }
}
