package cn.adlab.platform;

import static cn.adlab.platform.PartnerContracts.*;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class CampaignDao {
  private final JdbcClient db;

  CampaignDao(JdbcClient db) {
    this.db = db;
  }

  Review submit(String member, Submission s) {
    return db.sql(
            """
INSERT INTO campaign(id,member_id,submission_id,product_id,topic_id,title,creative_type,
  asset_url,landing_url,budget_cents,remaining_cents,starts_at,ends_at,status)
VALUES (:id,:member,:submission,:product,:topic,:title,:type,:asset,:landing,:budget,:budget,:start,:end,'PENDING')
ON CONFLICT (member_id, submission_id) DO UPDATE SET submission_id = EXCLUDED.submission_id
RETURNING id AS campaign_id,status,rejection_reason
""")
        .param("id", UUID.randomUUID())
        .param("member", member)
        .param("submission", s.submissionId())
        .param("product", s.productId())
        .param("topic", s.topicId())
        .param("title", s.title())
        .param("type", s.creativeType())
        .param("asset", s.assetUrl())
        .param("landing", s.landingUrl())
        .param("budget", s.budgetCents())
        .param("start", s.startsAt().atOffset(ZoneOffset.UTC))
        .param("end", s.endsAt().atOffset(ZoneOffset.UTC))
        .query(Review.class)
        .single();
  }

  Optional<Review> find(String member, UUID id) {
    return db.sql(
            "SELECT id AS campaign_id,status,rejection_reason FROM campaign WHERE member_id=:member"
                + " AND id=:id")
        .param("member", member)
        .param("id", id)
        .query(Review.class)
        .optional();
  }

  List<Map<String, Object>> list(String member) {
    return db.sql(
            """
SELECT c.id,c.title,c.topic_id,c.creative_type,c.status,c.budget_cents,c.remaining_cents,c.rejection_reason,
     c.asset_url,c.landing_url,m.name AS member_name,
     sum(CASE WHEN e.event_type='IMPRESSION' THEN 1 ELSE 0 END) AS impressions,
     sum(CASE WHEN e.event_type='CLICK' THEN 1 ELSE 0 END) AS clicks,
     coalesce(sum(e.charged_cents),0) AS spend_cents
FROM campaign c JOIN member m ON m.id=c.member_id
LEFT JOIN delivery d ON d.campaign_id=c.id LEFT JOIN ad_event e ON e.delivery_id=d.id
WHERE (:member='' OR c.member_id=:member) GROUP BY c.id,m.name ORDER BY c.created_at DESC,c.id
""")
        .param("member", member)
        .query()
        .listOfRows();
  }

  boolean change(UUID id, String member, String from, String alternate, String to, String reason) {
    return db.sql(
                """
                UPDATE campaign SET status=:to,rejection_reason=:reason
                WHERE id=:id AND (:member='' OR member_id=:member) AND status IN (:from, :alternate)
                """)
            .param("id", id)
            .param("member", member)
            .param("from", from)
            .param("alternate", alternate)
            .param("to", to)
            .param("reason", reason)
            .update()
        == 1;
  }

  Optional<Candidate> select(String context, String personal, String type, Instant cutoff) {
    return db.sql(
            """
WITH viewed AS (
  SELECT DISTINCT member_id,browse_key FROM browse_event
  WHERE topic_id=:context AND occurred_at>=:cutoff AND occurred_at<=now()
), related AS (
  SELECT e.topic_id,count(DISTINCT (e.member_id,e.browse_key)) AS together
  FROM viewed v JOIN browse_event e USING (member_id,browse_key)
  WHERE e.topic_id<>:context AND e.occurred_at>=:cutoff AND e.occurred_at<=now()
  GROUP BY e.topic_id HAVING count(DISTINCT (e.member_id,e.browse_key))>=2
)
SELECT c.id,c.title,c.creative_type,c.asset_url,c.landing_url,c.product_id,c.topic_id,
       CASE WHEN c.topic_id=:personal THEN 0 WHEN r.together IS NOT NULL THEN 1
            WHEN c.topic_id=:context THEN 2 ELSE 3 END AS priority,
       coalesce(r.together,0) AS together
FROM campaign c JOIN member m ON c.member_id=m.id LEFT JOIN related r ON r.topic_id=c.topic_id
WHERE m.enabled AND c.status='ACTIVE' AND c.creative_type=:type AND c.remaining_cents>=2
  AND c.starts_at<=now() AND c.ends_at>now()
  AND (c.topic_id=:personal OR r.together IS NOT NULL OR c.topic_id=:context OR c.topic_id='default')
ORDER BY priority,r.together DESC NULLS LAST,c.id
LIMIT 1
""")
        .param("context", context)
        .param("personal", personal)
        .param("type", type)
        .param("cutoff", cutoff.atOffset(ZoneOffset.UTC))
        .query(Candidate.class)
        .optional();
  }

  boolean debit(UUID id, int cents) {
    return db.sql(
                "UPDATE campaign SET remaining_cents=remaining_cents-:cents WHERE id=:id AND"
                    + " remaining_cents>=:cents")
            .param("id", id)
            .param("cents", cents)
            .update()
        == 1;
  }
}
