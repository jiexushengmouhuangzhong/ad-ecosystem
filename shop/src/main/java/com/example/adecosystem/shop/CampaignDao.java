package com.example.adecosystem.shop;

import static com.example.adecosystem.shop.ShopModels.CampaignDraft;
import static com.example.adecosystem.shop.ShopModels.CampaignStatus;
import static com.example.adecosystem.shop.ShopModels.CampaignSubmission;
import static com.example.adecosystem.shop.ShopModels.CreativeType;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class CampaignDao {
  private static final String SELECT =
      """
SELECT submission_id, product_id, topic_id, title, creative_type, asset_url, landing_url, budget_cents,
       starts_at, ends_at, platform_campaign_id, status, rejection_reason FROM shop_campaigns
""";
  private final JdbcClient jdbc;

  CampaignDao(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  void insert(CampaignSubmission draft) {
    jdbc.sql(
            """
INSERT INTO shop_campaigns (submission_id, product_id, topic_id, title, creative_type, asset_url,
    landing_url, budget_cents, starts_at, ends_at)
VALUES (:id, :product, :topic, :title, :type, :asset, :landing, :budget, :startAt, :endAt)
""")
        .param("id", draft.submissionId())
        .param("product", draft.productId())
        .param("topic", draft.topicId())
        .param("title", draft.title())
        .param("type", draft.creativeType().name())
        .param("asset", draft.assetUrl())
        .param("landing", draft.landingUrl())
        .param("budget", draft.budgetCents())
        .param("startAt", draft.startsAt().atOffset(ZoneOffset.UTC))
        .param("endAt", draft.endsAt().atOffset(ZoneOffset.UTC))
        .update();
  }

  List<CampaignDraft> list() {
    return jdbc.sql(SELECT + " ORDER BY created_at DESC, submission_id").query(this::row).list();
  }

  Optional<CampaignDraft> find(UUID id) {
    return jdbc.sql(SELECT + " WHERE submission_id = :id")
        .param("id", id)
        .query(this::row)
        .optional();
  }

  void freezeForSubmission(UUID id) {
    jdbc.sql(
            """
            UPDATE shop_campaigns SET status='SUBMITTING'
            WHERE submission_id=:id AND platform_campaign_id IS NULL AND status='DRAFT'
            """)
        .param("id", id)
        .update();
  }

  void restoreDraft(UUID id) {
    jdbc.sql(
            """
            UPDATE shop_campaigns SET status='DRAFT'
            WHERE submission_id=:id AND platform_campaign_id IS NULL AND status='SUBMITTING'
            """)
        .param("id", id)
        .update();
  }

  boolean updateDraft(CampaignSubmission draft) {
    return jdbc.sql(
                """
UPDATE shop_campaigns SET product_id=:product, topic_id=:topic, title=:title, creative_type=:type,
    asset_url=:asset, landing_url=:landing, budget_cents=:budget, starts_at=:startAt, ends_at=:endAt
WHERE submission_id=:id AND platform_campaign_id IS NULL AND status='DRAFT'
""")
            .param("id", draft.submissionId())
            .param("product", draft.productId())
            .param("topic", draft.topicId())
            .param("title", draft.title())
            .param("type", draft.creativeType().name())
            .param("asset", draft.assetUrl())
            .param("landing", draft.landingUrl())
            .param("budget", draft.budgetCents())
            .param("startAt", draft.startsAt().atOffset(ZoneOffset.UTC))
            .param("endAt", draft.endsAt().atOffset(ZoneOffset.UTC))
            .update()
        == 1;
  }

  void submitted(UUID id, CampaignStatus latest) {
    jdbc.sql(
            """
UPDATE shop_campaigns SET platform_campaign_id = :campaignId, status = :status, rejection_reason = :reason
WHERE submission_id = :id AND platform_campaign_id IS NULL
""")
        .param("id", id)
        .param("campaignId", latest.campaignId())
        .param("status", latest.status())
        .param("reason", latest.rejectionReason())
        .update();
  }

  void refreshStatus(UUID id, CampaignStatus latest) {
    jdbc.sql(
            """
            UPDATE shop_campaigns SET status = :status, rejection_reason = :reason
            WHERE submission_id = :id AND platform_campaign_id = :campaignId
            """)
        .param("id", id)
        .param("campaignId", latest.campaignId())
        .param("status", latest.status())
        .param("reason", latest.rejectionReason())
        .update();
  }

  private CampaignDraft row(ResultSet rs, int rn) throws SQLException {
    return new CampaignDraft(
        rs.getObject("submission_id", UUID.class),
        rs.getString("product_id"),
        rs.getString("topic_id"),
        rs.getString("title"),
        CreativeType.valueOf(rs.getString("creative_type")),
        rs.getString("asset_url"),
        rs.getString("landing_url"),
        rs.getInt("budget_cents"),
        rs.getObject("starts_at", OffsetDateTime.class).toInstant(),
        rs.getObject("ends_at", OffsetDateTime.class).toInstant(),
        rs.getString("platform_campaign_id"),
        rs.getString("status"),
        rs.getString("rejection_reason"));
  }
}
