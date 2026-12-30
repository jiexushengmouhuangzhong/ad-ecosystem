package cn.adlab.video;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
class PlatformClient {
    private final RestClient client;
    private final boolean enabled;

    PlatformClient(@Value("${video.partner-base-url}") String baseUrl, @Value("${video.partner-token}") String token) {
        var http = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(700)).build();
        var requests = new JdkClientHttpRequestFactory(http);
        requests.setReadTimeout(Duration.ofMillis(1200));
        this.client = RestClient.builder().baseUrl(baseUrl).requestFactory(requests)
            .defaultHeaders(headers -> { if (!token.isBlank()) headers.setBearerAuth(token); }).build();
        this.enabled = !token.isBlank();
    }

    Creative adFor(String topicId, String visitorAlias) {
        if (!enabled) return null;
        return client.post().uri("/partner/v1/ad-requests").body(new Request("video-feed", topicId, visitorAlias))
            .retrieve().body(Creative.class);
    }

    String redeem(String code) {
        if (!enabled) return null;
        Linked response = client.post().uri("/partner/v1/visitor-links/redeem").body(new LinkCode(code))
            .retrieve().body(Linked.class);
        return response == null ? null : response.visitorAlias();
    }

    boolean revoke(String alias) {
        if (!enabled) return false;
        client.post().uri("/partner/v1/visitor-links/revoke?kind=MEDIA").body(new Linked(alias))
            .retrieve().toBodilessEntity();
        return true;
    }

    String report(AdEventDao.PendingEvent event) {
        if (!enabled) return null;
        Reply response = client.post().uri("/partner/v1/ad-events")
            .body(new Callback(event.deliveryId(), event.eventType(), event.occurredAt().toInstant().toString()))
            .retrieve().body(Reply.class);
        return response == null ? null : response.status();
    }

    UUID clickToken(String deliveryId) {
        if (!enabled) return null;
        ClickReply response = client.post().uri("/partner/v1/ad-clicks/{id}", deliveryId)
                .retrieve().body(ClickReply.class);
        return response == null ? null : response.token();
    }

    record Creative(String deliveryId, String campaignId, String title, String creativeType,
                    String assetUrl, String landingUrl) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Request(String slotId, String topicId, String visitorAlias) {}
    record Callback(String deliveryId, String eventType, String occurredAt) {}
    record Reply(String status) {}
    record ClickReply(UUID token) {}
    record LinkCode(String code) {}
    record Linked(String visitorAlias) {}
}
