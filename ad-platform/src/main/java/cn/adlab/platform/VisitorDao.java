package cn.adlab.platform;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class VisitorDao {
  private final JdbcClient db;

  VisitorDao(JdbcClient db) {
    this.db = db;
  }

  void issue(String member, String key, String media, String codeHash) {
    db.sql(
            """
            INSERT INTO visitor_link(id,member_id,browse_key,media_member_id,code_hash,expires_at)
            VALUES (:id,:member,:key,:media,:hash, now() + interval '5 minutes')
            """)
        .param("id", UUID.randomUUID())
        .param("member", member)
        .param("key", key)
        .param("media", media)
        .param("hash", codeHash)
        .update();
  }

  boolean redeem(String media, String codeHash, String aliasHash) {
    return db.sql(
                """
                UPDATE visitor_link SET alias_hash=:alias,redeemed_at=now()
                WHERE media_member_id=:media AND code_hash=:code AND expires_at>now()
                  AND redeemed_at IS NULL AND revoked_at IS NULL
                """)
            .param("media", media)
            .param("code", codeHash)
            .param("alias", aliasHash)
            .update()
        == 1;
  }

  void revokeShop(String member, String key) {
    db.sql(
            "UPDATE visitor_link SET revoked_at=now() WHERE member_id=:member AND browse_key=:key"
                + " AND revoked_at IS NULL")
        .param("member", member)
        .param("key", key)
        .update();
  }

  void revokeMedia(String media, String aliasHash) {
    db.sql(
            "UPDATE visitor_link SET revoked_at=now() WHERE media_member_id=:media AND"
                + " alias_hash=:alias AND revoked_at IS NULL")
        .param("media", media)
        .param("alias", aliasHash)
        .update();
  }

  Optional<String> interest(String media, String aliasHash) {
    return db.sql(
            """
WITH linked AS (
  SELECT l.member_id,l.browse_key FROM visitor_link l JOIN member s ON l.member_id=s.id
  WHERE s.enabled AND l.media_member_id=:media AND l.alias_hash=:alias AND l.revoked_at IS NULL
), last_topic AS (
  SELECT e.topic_id FROM linked l JOIN browse_event e USING(member_id,browse_key)
  LEFT JOIN interest_override o USING(member_id,browse_key)
  WHERE e.occurred_at>=now()-interval '7 days' AND e.occurred_at<=now()
    AND e.occurred_at>coalesce(o.cleared_at,'-infinity'::timestamptz)
  ORDER BY e.occurred_at DESC,e.event_id LIMIT 1
)
SELECT coalesce((SELECT o.topic_id FROM linked JOIN interest_override o USING(member_id,browse_key)),
               (SELECT topic_id FROM last_topic),'')
""")
        .param("media", media)
        .param("alias", aliasHash)
        .query(String.class)
        .optional();
  }

  List<Map<String, Object>> active() {
    return db.sql(
            """
SELECT DISTINCT l.member_id,l.browse_key,o.topic_id FROM visitor_link l LEFT JOIN interest_override o USING(member_id,browse_key)
WHERE l.redeemed_at IS NOT NULL AND l.revoked_at IS NULL ORDER BY l.member_id,l.browse_key
""")
        .query()
        .listOfRows();
  }

  boolean edit(String member, String key, String topic) {
    return db.sql(
                """
INSERT INTO interest_override(member_id,browse_key,topic_id,cleared_at)
SELECT :member,:key,:topic,now() WHERE EXISTS(
  SELECT 1 FROM visitor_link WHERE member_id=:member AND browse_key=:key AND redeemed_at IS NOT NULL AND revoked_at IS NULL)
ON CONFLICT(member_id,browse_key) DO UPDATE SET topic_id=EXCLUDED.topic_id,cleared_at=EXCLUDED.cleared_at
""")
            .param("member", member)
            .param("key", key)
            .param("topic", topic)
            .update()
        == 1;
  }
}
