package com.example.adecosystem.shop;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

final class ShopModels {
  static final String IDENTIFIER = "[a-z0-9]+(?:-[a-z0-9]+)*";

  private ShopModels() {}

  record Product(
      String productId,
      String topicId,
      String name,
      String category,
      String description,
      int priceCents,
      String imageUrl,
      boolean enabled) {}

  record ProductInput(
      @NotBlank @Size(max = 70) @Pattern(regexp = IDENTIFIER) String productId,
      @NotBlank @Size(max = 70) @Pattern(regexp = IDENTIFIER) String topicId,
      @NotBlank @Size(max = 120) String name,
      @NotBlank @Size(max = 40) String category,
      @NotBlank @Size(max = 600) String description,
      @Min(0) @Max(100000000) int priceCents,
      @Size(max = 600) String imageUrl,
      boolean enabled) {}

  record BrowseEvent(
      UUID eventId, UUID browseKey, String productId, String topicId, Instant occurredAt) {}

  record PendingEvent(BrowseEvent event, int attempts) {}

  record PersonalizationRequest(@NotBlank @Pattern(regexp = "news|video") String mediaMemberId) {}

  record VisitorCode(String code) {}

  record LinkStatus(String status) {}

  record CampaignInput(
      @NotBlank @Size(max = 70) @Pattern(regexp = IDENTIFIER) String productId,
      @NotBlank @Size(max = 120) String title,
      @NotNull CreativeType creativeType,
      @NotBlank @Size(max = 600) String assetUrl,
      @NotBlank @Size(max = 600) String landingUrl,
      @Min(2) @Max(100000000) int budgetCents,
      @NotNull Instant startsAt,
      @NotNull Instant endsAt) {}

  enum CreativeType {
    IMAGE,
    VIDEO
  }

  record CampaignSubmission(
      UUID submissionId,
      String productId,
      String topicId,
      String title,
      CreativeType creativeType,
      String assetUrl,
      String landingUrl,
      int budgetCents,
      Instant startsAt,
      Instant endsAt) {}

  record CampaignDraft(
      UUID submissionId,
      String productId,
      String topicId,
      String title,
      CreativeType creativeType,
      String assetUrl,
      String landingUrl,
      int budgetCents,
      Instant startsAt,
      Instant endsAt,
      String campaignId,
      String status,
      String rejectionReason) {
    CampaignSubmission submission() {
      return new CampaignSubmission(
          submissionId,
          productId,
          topicId,
          title,
          creativeType,
          assetUrl,
          landingUrl,
          budgetCents,
          startsAt,
          endsAt);
    }
  }

  record CampaignStatus(String campaignId, String status, String rejectionReason) {}
}
