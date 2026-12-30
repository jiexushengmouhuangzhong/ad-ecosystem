package com.example.adecosystem.shop;

import static com.example.adecosystem.shop.ShopModels.BrowseEvent;
import static com.example.adecosystem.shop.ShopModels.CampaignStatus;
import static com.example.adecosystem.shop.ShopModels.CampaignSubmission;
import static com.example.adecosystem.shop.ShopModels.LinkStatus;
import static com.example.adecosystem.shop.ShopModels.VisitorCode;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
class PlatformClient {
    private final RestClient client;

    PlatformClient(RestClient.Builder builder, @Value("${shop.partner-base-url}") String baseUrl,
                   @Value("${shop.partner-token}") String token) {
        var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        var factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(3));
        this.client = builder.baseUrl(baseUrl.replaceAll("/+$", ""))
                .requestFactory(factory).defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + token).build();
    }

    void send(BrowseEvent event) {
        client.post().uri("/partner/v1/browse-events").contentType(MediaType.APPLICATION_JSON)
                .body(event).retrieve().toBodilessEntity();
    }

    void confirmArrival(String productId, UUID token) {
        client.post().uri("/partner/v1/product-arrivals").contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("productId", productId, "token", token)).retrieve().toBodilessEntity();
    }

    CampaignStatus submit(CampaignSubmission campaign) {
        return checked(client.post().uri("/partner/v1/campaigns").contentType(MediaType.APPLICATION_JSON)
                .body(campaign).retrieve().body(CampaignStatus.class));
    }

    CampaignStatus status(String id) {
        return checked(client.get().uri("/partner/v1/campaigns/{id}", id).retrieve().body(CampaignStatus.class));
    }

    VisitorCode issueVisitorCode(UUID browseKey, String memberId) {
        VisitorCode result = client.post().uri("/partner/v1/visitor-links").contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("browseKey", browseKey, "mediaMemberId", memberId)).retrieve().body(VisitorCode.class);
        if (result == null || result.code() == null || result.code().isBlank()) {
            throw new RestClientException("Incomplete visitor code response");
        }
        return result;
    }

    LinkStatus revokeVisitorLinks(UUID browseKey) {
        LinkStatus result = client.post().uri("/partner/v1/visitor-links/revoke?kind=SHOP")
                .contentType(MediaType.APPLICATION_JSON).body(Map.of("browseKey", browseKey))
                .retrieve().body(LinkStatus.class);
        if (result == null || result.status() == null) {
            throw new RestClientException("Incomplete unlink response");
        }
        return result;
    }

    private CampaignStatus checked(CampaignStatus result) {
        if (result == null || result.campaignId() == null || result.status() == null || result.status().isBlank()) {
            throw new RestClientException("Incomplete campaign response");
        }
        return result;
    }
}
