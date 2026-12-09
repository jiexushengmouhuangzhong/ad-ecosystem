package com.example.adnews.ads;

public record AdCreative(
        String deliveryId,
        String campaignId,
        String title,
        String creativeType,
        String assetUrl,
        String landingUrl) {
}
