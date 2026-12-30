package com.example.adnews.ads;

import com.example.adnews.article.Article;
import com.example.adnews.article.ArticleService;
import com.example.adnews.web.WebLinks;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;

@Service
public class NewsAdService {
    private final ArticleService articles;
    private final PlatformClient platform;
    private final AdDeliveryDao deliveries;

    public NewsAdService(ArticleService articles, PlatformClient platform, AdDeliveryDao deliveries) {
        this.articles = articles;
        this.platform = platform;
        this.deliveries = deliveries;
    }

    public Optional<AdView> loadAd(String slug, String visitorAlias) {
        Article article = articles.publicArticle(slug);
        return platform.requestAd(article.topicId(), visitorAlias).filter(this::valid).map(creative -> {
            deliveries.remember(article.slug(), creative);
            String actions = "/api/ads/" + creative.deliveryId();
            return new AdView(creative.deliveryId(), creative.campaignId(), creative.title(), creative.creativeType(),
                    creative.assetUrl(), creative.landingUrl(), actions + "/impression", actions + "/click");
        });
    }

    @Transactional
    public URI record(String deliveryId, AdEventType type) {
        URI landing = deliveries.landingUrl(deliveryId).flatMap(WebLinks::absolute)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "该广告投放记录不存在。"));
        deliveries.enqueue(deliveryId, type);
        return landing;
    }

    URI clickDestination(String deliveryId, URI landing) {
        return platform.clickToken(deliveryId).map(token -> UriComponentsBuilder.fromUri(landing)
                .replaceQueryParam("adArrival", token).build(true).toUri()).orElse(landing);
    }

    @Scheduled(fixedDelay = 750)
    public void publishPendingEvents() {
        for (AdEvent event : deliveries.claimDue()) {
            if (event.occurredAt().plus(Duration.ofHours(24)).isBefore(Instant.now())) {
                deliveries.finish(event, "REJECTED", "EXPIRED");
                continue;
            }
            PlatformClient.EventResult attempt = platform.send(event);
            if (attempt.retryable()) {
                long delay = Math.min(300, 1L << Math.min(event.attempts(), 9));
                deliveries.retry(event, delay);
                continue;
            }
            deliveries.finish(event, attempt.rejected() ? "REJECTED" : "SENT", attempt.result());
        }
    }

    private boolean valid(AdCreative item) {
        return "IMAGE".equals(item.creativeType())
                && item.deliveryId() != null && item.deliveryId().matches("[A-Za-z0-9_-]{1,128}")
                && WebLinks.absolute(item.assetUrl()).isPresent() && WebLinks.absolute(item.landingUrl()).isPresent();
    }

    public record AdView(String deliveryId, String campaignId, String title, String creativeType,
            String assetUrl, String landingUrl, String impressionUrl, String clickUrl) {
    }
}
