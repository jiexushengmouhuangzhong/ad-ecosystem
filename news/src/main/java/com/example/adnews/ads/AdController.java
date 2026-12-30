package com.example.adnews.ads;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class AdController {
  private static final String ISSUED_RECEIPTS = "news-issued-ad-receipts";
  private static final Duration RECEIPT_LIFETIME = Duration.ofMinutes(30);
  private final NewsAdService ads;

  public AdController(NewsAdService ads) {
    this.ads = ads;
  }

  @GetMapping("/api/articles/{slug}/ad")
  ResponseEntity<NewsAdService.AdView> find(@PathVariable String slug, HttpServletRequest request) {
    return ads.loadAd(slug, VisitorLinkController.visitorAlias(request))
        .map(
            ad -> {
              HttpSession session = request.getSession();
              synchronized (session) {
                Instant now = Instant.now();
                Map<String, Instant> receipts = receipts(session);
                receipts.values().removeIf(expiresAt -> !expiresAt.isAfter(now));
                receipts.put(ad.deliveryId(), now.plus(RECEIPT_LIFETIME));
              }
              return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ad);
            })
        .orElseGet(() -> ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build());
  }

  @PostMapping("/api/ads/{deliveryId}/impression")
  ResponseEntity<Map<String, String>> impression(
      @PathVariable String deliveryId, HttpServletRequest request) {
    requireReceipt(request, deliveryId);
    ads.record(deliveryId, AdEventType.IMPRESSION);
    return ResponseEntity.accepted()
        .cacheControl(CacheControl.noStore())
        .body(Map.of("status", "QUEUED"));
  }

  @GetMapping("/api/ads/{deliveryId}/click")
  ResponseEntity<Void> click(@PathVariable String deliveryId, HttpServletRequest request) {
    requireReceipt(request, deliveryId);
    var landing = ads.record(deliveryId, AdEventType.CLICK);
    return ResponseEntity.status(HttpStatus.SEE_OTHER)
        .cacheControl(CacheControl.noStore())
        .header("Referrer-Policy", "no-referrer")
        .location(ads.clickDestination(deliveryId, landing))
        .build();
  }

  private void requireReceipt(HttpServletRequest request, String deliveryId) {
    HttpSession session = request.getSession(false);
    if (session != null) {
      synchronized (session) {
        Instant expiresAt = receipts(session).get(deliveryId);
        if (expiresAt != null && expiresAt.isAfter(Instant.now())) return;
      }
    }
    throw new ResponseStatusException(HttpStatus.NOT_FOUND, "当前会话没有这条广告回执，请刷新文章。");
  }

  @SuppressWarnings("unchecked")
  private Map<String, Instant> receipts(HttpSession session) {
    Object existing = session.getAttribute(ISSUED_RECEIPTS);
    if (existing != null) return (Map<String, Instant>) existing;
    var receipts = new HashMap<String, Instant>();
    session.setAttribute(ISSUED_RECEIPTS, receipts);
    return receipts;
  }
}
