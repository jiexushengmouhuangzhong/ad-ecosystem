package cn.adlab.platform;

import java.time.Instant;
import java.util.UUID;

final class PartnerContracts {
  record Browse(
      String eventId, String browseKey, String productId, String topicId, Instant occurredAt) {}

  record Submission(
      String submissionId,
      String productId,
      String topicId,
      String title,
      String creativeType,
      String assetUrl,
      String landingUrl,
      Integer budgetCents,
      Instant startsAt,
      Instant endsAt) {}

  record Review(UUID campaignId, String status, String rejectionReason) {}

  record Request(String slotId, String topicId, String visitorAlias) {}

  record Ad(
      UUID deliveryId,
      UUID campaignId,
      String title,
      String creativeType,
      String assetUrl,
      String landingUrl) {}

  record Event(UUID deliveryId, String eventType, Instant occurredAt) {}

  record Result(String status) {}

  record Member(String id, String name, String kind, boolean enabled) {}

  record Slot(String id, String memberId, String name, String creativeType, boolean enabled) {}

  record Candidate(
      UUID id, String title, String creativeType, String assetUrl, String landingUrl,
      String productId, String topicId, int priority, long together) {}

  record Receipt(
      UUID campaignId, String memberId, Instant createdAt, int impressionCents, int clickCents,
      boolean arrivalEligible) {}

  record ArrivalToken(UUID token) {}

  record Arrival(UUID token, String productId) {}

  record LinkIssue(String browseKey, String mediaMemberId) {}

  record LinkRedeem(String code) {}

  record LinkRevoke(String browseKey, String visitorAlias) {}

  record Code(String code) {}

  record Alias(String visitorAlias) {}

  record Visitor(String memberId, String browseKey) {}
}
