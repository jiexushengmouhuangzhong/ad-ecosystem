package cn.adlab.platform;

import static cn.adlab.platform.PartnerContracts.*;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class MeasurementDao {
  private final JdbcClient db;

  MeasurementDao(JdbcClient db) {
    this.db = db;
  }

  void browse(String member, Browse e) {
    db.sql(
            """
            INSERT INTO browse_event(member_id,event_id,browse_key,product_id,topic_id,occurred_at)
            VALUES (:member,:event,:key,:product,:topic,:occurred) ON CONFLICT DO NOTHING
            """)
        .param("member", member)
        .param("event", e.eventId())
        .param("key", e.browseKey())
        .param("product", e.productId())
        .param("topic", e.topicId())
        .param("occurred", e.occurredAt().atOffset(ZoneOffset.UTC))
        .update();
  }

  List<Map<String, Object>> related(String topic, Instant cutoff) {
    return db.sql(
            """
WITH source_users AS (SELECT DISTINCT member_id,browse_key FROM browse_event
  WHERE topic_id=:topic AND occurred_at>=:cutoff AND occurred_at<=now())
SELECT e.topic_id,t.name,count(DISTINCT (e.member_id,e.browse_key)) AS together,
       (SELECT count(*) FROM source_users) AS source_users
FROM source_users v JOIN browse_event e USING(member_id,browse_key) JOIN topic t ON t.id=e.topic_id
WHERE e.topic_id<>:topic AND e.occurred_at>=:cutoff AND e.occurred_at<=now()
GROUP BY e.topic_id,t.name HAVING count(DISTINCT (e.member_id,e.browse_key))>=2
ORDER BY together DESC,e.topic_id
""")
        .param("topic", topic)
        .param("cutoff", cutoff.atOffset(ZoneOffset.UTC))
        .query()
        .listOfRows();
  }

  void deliver(UUID id, UUID campaign, Slot slot, boolean arrivalEligible) {
    db.sql(
            """
            INSERT INTO delivery(id,campaign_id,slot_id,member_id,impression_cents,click_cents,arrival_eligible)
            VALUES(:id,:campaign,:slot,:member,2,30,:arrivalEligible)
            """)
        .param("id", id)
        .param("campaign", campaign)
        .param("slot", slot.id())
        .param("member", slot.memberId())
        .param("arrivalEligible", arrivalEligible)
        .update();
  }

  Optional<Receipt> lockReceipt(UUID id, String member) {
    return db.sql(
            """
            SELECT campaign_id,member_id,created_at,impression_cents,click_cents,arrival_eligible FROM delivery
            WHERE id=:id AND member_id=:member FOR UPDATE
            """)
        .param("id", id)
        .param("member", member)
        .query(
            (r, row) ->
                new Receipt(
                    r.getObject("campaign_id", UUID.class),
                    r.getString("member_id"),
                    r.getTimestamp("created_at").toInstant(),
                    r.getInt("impression_cents"),
                    r.getInt("click_cents"),
                    r.getBoolean("arrival_eligible")))
        .optional();
  }

  boolean exists(UUID id, String type) {
    return db.sql(
            "SELECT EXISTS(SELECT 1 FROM ad_event WHERE delivery_id=:id AND event_type=:type)")
        .param("id", id)
        .param("type", type)
        .query(Boolean.class)
        .single();
  }

  void record(Event e, int charged) {
    db.sql(
            "INSERT INTO ad_event(delivery_id,event_type,occurred_at,charged_cents)"
                + " VALUES(:id,:type,:time,:charged)")
        .param("id", e.deliveryId())
        .param("type", e.eventType())
        .param("time", e.occurredAt().atOffset(ZoneOffset.UTC))
        .param("charged", charged)
        .update();
  }

  UUID issueArrival(UUID deliveryId, UUID token) {
    db.sql("""
        INSERT INTO ad_click_arrival(delivery_id,token,expires_at)
        SELECT delivery_id,:token,occurred_at+interval '30 minutes' FROM ad_event
        WHERE delivery_id=:id AND event_type='CLICK' AND occurred_at+interval '30 minutes'>now()
        ON CONFLICT (delivery_id) DO NOTHING
        """).param("id", deliveryId).param("token", token).update();
    return db.sql("SELECT token FROM ad_click_arrival WHERE delivery_id=:id AND expires_at>now()")
        .param("id", deliveryId).query(UUID.class).optional().orElse(null);
  }

  void recordArrival(String member, Arrival arrival) {
    db.sql("""
        UPDATE ad_click_arrival a SET arrived_at=now()
        FROM delivery d JOIN campaign c ON c.id=d.campaign_id
        WHERE a.delivery_id=d.id AND a.token=:token AND a.expires_at>now() AND a.arrived_at IS NULL
          AND c.member_id=:member AND c.product_id=:product
        """).param("token", arrival.token()).param("member", member)
        .param("product", arrival.productId()).update();
  }

  List<Map<String, Object>> revenue(String member) {
    return db.sql(
            """
SELECT s.id,s.name,s.creative_type,s.enabled,count(d.id) FILTER (WHERE e.event_type='IMPRESSION') AS impressions,
       count(d.id) FILTER (WHERE e.event_type='CLICK') AS clicks,coalesce(sum(e.charged_cents),0) AS revenue_cents
FROM slot s LEFT JOIN delivery d ON d.slot_id=s.id LEFT JOIN ad_event e ON e.delivery_id=d.id
WHERE s.member_id=:member GROUP BY s.id ORDER BY s.id
""")
        .param("member", member)
        .query()
        .listOfRows();
  }

  List<Map<String, Object>> report(
      String member,
      boolean advertiser,
      OffsetDateTime from,
      OffsetDateTime to,
      List<UUID> campaigns,
      String media,
      String slot) {
    return db.sql(
            """
            SELECT (e.occurred_at AT TIME ZONE 'Asia/Shanghai')::date AS day,
                   c.id AS campaign_id,c.title,d.member_id AS media_id,m.name AS media_name,
                   d.slot_id,s.name AS slot_name,
                   count(*) FILTER (WHERE e.event_type='IMPRESSION') AS impressions,
                   count(*) FILTER (WHERE e.event_type='CLICK') AS clicks,
                   count(*) FILTER (WHERE e.charged_cents=0) AS unbilled,
                   sum(e.charged_cents) AS amount_cents,
                   CASE WHEN bool_or(d.arrival_eligible) THEN count(a.arrived_at) END AS arrivals
            FROM ad_event e JOIN delivery d ON d.id=e.delivery_id
            JOIN campaign c ON c.id=d.campaign_id JOIN member m ON m.id=d.member_id
            JOIN slot s ON s.id=d.slot_id
            LEFT JOIN ad_click_arrival a ON a.delivery_id=d.id AND e.event_type='CLICK'
            WHERE e.occurred_at >= :from AND e.occurred_at < :to
              AND (CASE WHEN :advertiser THEN c.member_id=:member ELSE d.member_id=:member END)
              AND (:allCampaigns OR c.id IN (:campaigns))
              AND (:media='' OR d.member_id=:media) AND (:slot='' OR d.slot_id=:slot)
            GROUP BY day,c.id,c.title,d.member_id,m.name,d.slot_id,s.name
            ORDER BY day DESC,m.name,s.name,c.title,c.id
            """)
        .param("from", from)
        .param("to", to)
        .param("member", member)
        .param("advertiser", advertiser)
        .param("allCampaigns", campaigns.isEmpty())
        .param("campaigns", campaigns.isEmpty() ? List.of(new UUID(0, 0)) : campaigns)
        .param("media", media)
        .param("slot", slot)
        .query()
        .listOfRows();
  }

  List<Map<String, Object>> reportFilters(String member, boolean advertiser) {
    return db.sql(
            """
SELECT DISTINCT c.id AS campaign_id,c.title,d.member_id AS media_id,m.name AS media_name,
                d.slot_id,s.name AS slot_name
FROM delivery d JOIN campaign c ON c.id=d.campaign_id JOIN member m ON m.id=d.member_id
JOIN slot s ON s.id=d.slot_id
WHERE CASE WHEN :advertiser THEN c.member_id=:member ELSE d.member_id=:member END
ORDER BY c.title,m.name,s.name
""")
        .param("member", member)
        .param("advertiser", advertiser)
        .query()
        .listOfRows();
  }
}
