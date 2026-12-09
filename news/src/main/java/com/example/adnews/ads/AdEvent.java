package com.example.adnews.ads;

import java.time.Instant;

record AdEvent(String deliveryId, AdEventType eventType, Instant occurredAt, int attempts) {
}
