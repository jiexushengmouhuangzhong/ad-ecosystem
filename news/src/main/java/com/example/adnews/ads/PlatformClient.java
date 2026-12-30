package com.example.adnews.ads;

import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Component
public class PlatformClient {
    private static final Logger LOG = LoggerFactory.getLogger(PlatformClient.class);
    private final RestClient client;
    private final boolean enabled;

    public PlatformClient(RestClient.Builder builder, @Value("${news.partner.base-url}") String baseUrl,
            @Value("${news.partner.token}") String token) {
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(500)).build();
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(http);
        requests.setReadTimeout(Duration.ofMillis(950));
        this.enabled = !token.isBlank();
        this.client = builder.baseUrl(baseUrl).requestFactory(requests)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + token).build();
    }

    public Optional<AdCreative> requestAd(String topicId, String visitorAlias) {
        if (!enabled) {
            return Optional.empty();
        }
        try {
            Map<String, String> request = visitorAlias == null
                    ? Map.of("slotId", "news-detail", "topicId", topicId)
                    : Map.of("slotId", "news-detail", "topicId", topicId, "visitorAlias", visitorAlias);
            return Optional.ofNullable(client.post().uri("/partner/v1/ad-requests")
                    .contentType(MediaType.APPLICATION_JSON).body(request)
                    .retrieve().body(AdCreative.class));
        } catch (RestClientException unavailable) {
            LOG.debug("News ad unavailable for topic {}", topicId);
            return Optional.empty();
        }
    }

    Optional<String> redeem(String code) {
        if (!enabled) {
            return Optional.empty();
        }
        try {
            VisitorLink link = client.post().uri("/partner/v1/visitor-links/redeem")
                    .contentType(MediaType.APPLICATION_JSON).body(Map.of("code", code))
                    .retrieve().body(VisitorLink.class);
            return Optional.ofNullable(link).map(VisitorLink::visitorAlias).filter(alias -> !alias.isBlank());
        } catch (RestClientException unavailable) {
            return Optional.empty();
        }
    }

    void revoke(String alias) {
        if (!enabled) {
            return;
        }
        try {
            client.post().uri("/partner/v1/visitor-links/revoke?kind=MEDIA")
                    .contentType(MediaType.APPLICATION_JSON).body(Map.of("visitorAlias", alias))
                    .retrieve().toBodilessEntity();
        } catch (RestClientException unavailable) {
            LOG.debug("Platform did not respond to news consent revocation");
        }
    }

    EventResult send(AdEvent event) {
        if (!enabled) {
            return new EventResult(false, "PARTNER_NOT_CONFIGURED");
        }
        try {
            EventResponse response = client.post().uri("/partner/v1/ad-events")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new EventRequest(event.deliveryId(), event.eventType(), event.occurredAt()))
                    .retrieve().body(EventResponse.class);
            return new EventResult(false, response == null || response.status() == null
                    ? "ACCEPTED" : response.status().substring(0, Math.min(80, response.status().length())));
        } catch (RestClientResponseException rejected) {
            int code = rejected.getStatusCode().value();
            boolean retryable = rejected.getStatusCode().is5xxServerError() || code == 408 || code == 429;
            return new EventResult(retryable, "HTTP_" + code);
        } catch (RestClientException unavailable) {
            return new EventResult(true, "UNAVAILABLE");
        }
    }

    Optional<UUID> clickToken(String deliveryId) {
        if (!enabled) return Optional.empty();
        try {
            return Optional.ofNullable(client.post().uri("/partner/v1/ad-clicks/{id}", deliveryId)
                    .retrieve().body(ClickReply.class)).map(ClickReply::token);
        } catch (RestClientException unavailable) {
            return Optional.empty();
        }
    }

    record ClickReply(UUID token) {
    }

    record EventRequest(String deliveryId, AdEventType eventType, Instant occurredAt) {
    }

    record EventResponse(String status) {
    }

    record VisitorLink(String visitorAlias) {
    }

    record EventResult(boolean retryable, String result) {
        boolean rejected() {
            return result.startsWith("HTTP_") || result.equals("PARTNER_NOT_CONFIGURED");
        }
    }
}
