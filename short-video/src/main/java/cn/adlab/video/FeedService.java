package cn.adlab.video;

import java.net.URI;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;

@Service
class FeedService {
    private static final Logger log = LoggerFactory.getLogger(FeedService.class);
    private static final Set<String> TOPICS = Set.of("backpack", "trekking-pole", "water-bottle", "earbuds", "earbud-case");
    private static final Set<String> RECORDED_STATUSES = Set.of("CHARGED", "DUPLICATE", "UNBILLED", "ACCEPTED");
    private final VideoDao videos;
    private final AdEventDao events;
    private final PlatformClient platform;

    FeedService(VideoDao videos, AdEventDao events, PlatformClient platform) {
        this.videos = videos;
        this.events = events;
        this.platform = platform;
    }

    List<Video> published() {
        return videos.published();
    }

    boolean ready() {
        try {
            return videos.reachable();
        } catch (DataAccessException error) {
            return false;
        }
    }

    List<Video> all() {
        return videos.all();
    }

    Optional<PlatformClient.Creative> adAfter(String videoId, UUID viewerId, String visitorAlias) {
        var source = videos.findPublished(videoId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        PlatformClient.Creative creative;
        try {
            creative = platform.adFor(source.topicId(), visitorAlias);
        } catch (RestClientException error) {
            log.debug("Partner ad request failed for topic {}", source.topicId());
            return Optional.empty();
        }
        if (creative == null || !"VIDEO".equals(creative.creativeType()) || creative.deliveryId() == null
                || creative.deliveryId().isBlank() || creative.deliveryId().length() > 100
                || !safeAsset(creative.assetUrl()) || !safeAbsolute(creative.landingUrl())) {
            return Optional.empty();
        }
        events.saveDelivery(creative.deliveryId(), viewerId, creative.landingUrl());
        return Optional.of(creative);
    }

    URI click(String deliveryId, UUID viewerId) {
        URI landing = events.landing(deliveryId, viewerId).map(URI::create)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown delivery"));
        events.enqueue(deliveryId, "CLICK");
        try {
            UUID token = platform.clickToken(deliveryId);
            if (token != null) {
                return UriComponentsBuilder.fromUri(landing).replaceQueryParam("adArrival", token).build(true).toUri();
            }
        } catch (RestClientException unavailable) {
            log.debug("Partner click could not be confirmed, using the queued event");
        }
        return landing;
    }

    void record(String deliveryId, String type, UUID viewerId) {
        if (!Set.of("IMPRESSION", "CLICK").contains(type)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown advertising event");
        }
        if (!events.ownedDelivery(deliveryId, viewerId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown delivery");
        }
        events.enqueue(deliveryId, type);
    }

    String redeem(String code) {
        try {
            String alias = platform.redeem(code.strip());
            if (alias != null && !alias.isBlank()) return alias;
        } catch (RestClientResponseException error) {
            int status = error.getStatusCode().value();
            if (status == 400 || status == 404 || status == 409 || status == 410 || status == 422) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid or expired code");
            }
        } catch (RestClientException error) {
            log.debug("Partner link redemption unavailable");
        }
        throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Partner unavailable");
    }

    void revoke(String alias) {
        try {
            if (platform.revoke(alias)) return;
        } catch (RestClientResponseException error) {
            if (error.getStatusCode().value() == 404 || error.getStatusCode().value() == 410) return;
        } catch (RestClientException error) {
            log.debug("Partner link revocation unavailable");
        }
        throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Partner unavailable");
    }

    @Scheduled(fixedDelay = 900)
    void sendEvents() {
        for (var event : events.claimDue()) {
            try {
                String status = platform.report(event);
                if (status != null && RECORDED_STATUSES.contains(status)) {
                    events.finish(event, status);
                } else {
                    events.retryLater(event);
                }
            } catch (RestClientResponseException error) {
                int status = error.getStatusCode().value();
                if (status == 400 || status == 404 || status == 410 || status == 422) {
                    events.finish(event, "REJECTED");
                    log.warn("Partner rejected video event for delivery {} with HTTP {}", event.deliveryId(), status);
                } else {
                    events.retryLater(event);
                    log.debug("Partner will be retried for delivery {}", event.deliveryId());
                }
            } catch (RestClientException error) {
                events.retryLater(event);
                log.debug("Partner will be retried for delivery {}", event.deliveryId());
            }
        }
    }

    Video create(VideoInput input) {
        Video video = fromInput(UUID.randomUUID().toString(), input);
        videos.insert(video);
        return video;
    }

    Video update(String id, VideoInput input) {
        Video video = fromInput(id, input);
        if (!videos.update(video)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return video;
    }

    void delete(String id) {
        if (!videos.delete(id)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }

    private Video fromInput(String id, VideoInput input) {
        String poster = input.posterUrl() == null || input.posterUrl().isBlank() ? null : input.posterUrl().strip();
        if (!TOPICS.contains(input.topicId()) || !safeAsset(input.assetUrl()) || (poster != null && !safeAsset(poster))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid topic or media URL");
        }
        return new Video(id, input.title().strip(), input.description().strip(), input.creator().strip(),
            input.topicId(), input.assetUrl().strip(), poster, input.position(), input.published());
    }

    private static boolean safeAsset(String value) {
        if (value == null || value.isBlank()) return false;
        return value.startsWith("/media/") && !value.contains("\\") || safeAbsolute(value);
    }

    private static boolean safeAbsolute(String value) {
        if (value == null || value.isBlank()) return false;
        try {
            URI uri = URI.create(value.strip());
            return ("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                && uri.getHost() != null && uri.getUserInfo() == null;
        } catch (IllegalArgumentException error) {
            return false;
        }
    }

    record VideoInput(@NotBlank @Size(max = 100) String title,
                      @NotBlank @Size(max = 350) String description,
                      @NotBlank @Size(max = 80) String creator,
                      @NotBlank @Size(max = 60) String topicId,
                      @NotBlank @Size(max = 600) String assetUrl,
                      @Size(max = 600) String posterUrl,
                      @Min(0) @Max(100000) int position,
                      boolean published) {}
}
