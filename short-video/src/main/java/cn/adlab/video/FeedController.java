package cn.adlab.video;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
class FeedController {
    private static final String VIEWER = "video-viewer";
    private static final String AD_ALIAS = "video-ad-alias";
    private final FeedService feed;

    FeedController(FeedService feed) {
        this.feed = feed;
    }

    @GetMapping({"/health", "/healthz", "/api/health"})
    ResponseEntity<Map<String, String>> health() {
        return feed.ready() ? ResponseEntity.ok(Map.of("status", "UP"))
            : ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("status", "DOWN"));
    }

    @GetMapping("/api/csrf")
    ResponseEntity<Map<String, String>> csrf(CsrfToken csrf) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .body(Map.of("token", csrf.getToken(), "headerName", csrf.getHeaderName()));
    }

    @GetMapping("/api/videos")
    List<Video> videos() {
        return feed.published();
    }

    @GetMapping("/api/videos/{id}/ad")
    ResponseEntity<AdView> ad(@PathVariable String id, HttpSession session) {
        return feed.adAfter(id, viewer(session), (String) session.getAttribute(AD_ALIAS)).map(creative -> ResponseEntity.ok()
                .cacheControl(CacheControl.noStore()).body(new AdView(creative.deliveryId(), creative.campaignId(),
                    creative.title(), creative.creativeType(), creative.assetUrl(), creative.landingUrl(),
                    "/api/ads/" + creative.deliveryId() + "/click")))
            .orElseGet(() -> ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build());
    }

    record AdView(String deliveryId, String campaignId, String title, String creativeType,
                  String assetUrl, String landingUrl, String clickUrl) {}

    @GetMapping("/api/ads/{deliveryId}/click")
    ResponseEntity<Void> click(@PathVariable String deliveryId, HttpSession session) {
        return ResponseEntity.status(HttpStatus.SEE_OTHER).cacheControl(CacheControl.noStore())
            .header("Referrer-Policy", "no-referrer").location(feed.click(deliveryId, viewer(session))).build();
    }

    @PostMapping("/api/ad-events")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void event(@Valid @RequestBody Event event, HttpSession session) {
        feed.record(event.deliveryId(), event.eventType(), viewer(session));
    }

    @GetMapping("/api/visitor-link")
    ResponseEntity<Map<String, Boolean>> linkStatus(HttpSession session) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .body(Map.of("linked", session.getAttribute(AD_ALIAS) != null));
    }

    @PostMapping("/api/visitor-link")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void link(@Valid @RequestBody Link input, HttpSession session) {
        synchronized (session) {
            if (session.getAttribute(AD_ALIAS) != null) throw new ResponseStatusException(HttpStatus.CONFLICT);
            session.setAttribute(AD_ALIAS, feed.redeem(input.code()));
        }
    }

    @DeleteMapping("/api/visitor-link")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unlink(HttpSession session) {
        synchronized (session) {
            String alias = (String) session.getAttribute(AD_ALIAS);
            if (alias != null) {
                feed.revoke(alias);
                session.removeAttribute(AD_ALIAS);
            }
        }
    }

    @GetMapping("/api/admin/videos")
    List<Video> adminVideos() {
        return feed.all();
    }

    @PostMapping("/api/admin/videos")
    @ResponseStatus(HttpStatus.CREATED)
    Video create(@Valid @RequestBody FeedService.VideoInput input) {
        return feed.create(input);
    }

    @PutMapping("/api/admin/videos/{id}")
    Video update(@PathVariable String id, @Valid @RequestBody FeedService.VideoInput input) {
        return feed.update(id, input);
    }

    @DeleteMapping("/api/admin/videos/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable String id) {
        feed.delete(id);
    }

    private UUID viewer(HttpSession session) {
        synchronized (session) {
            UUID id = (UUID) session.getAttribute(VIEWER);
            if (id == null) {
                id = UUID.randomUUID();
                session.setAttribute(VIEWER, id);
            }
            return id;
        }
    }

    record Event(@NotBlank @Size(max = 100) String deliveryId,
                 @NotBlank @Size(max = 12) String eventType) {}

    record Link(@NotBlank @Size(max = 200) String code) {}
}
