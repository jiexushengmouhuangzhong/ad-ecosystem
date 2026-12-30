package com.example.adecosystem.shop;

import static com.example.adecosystem.shop.ShopModels.CampaignDraft;
import static com.example.adecosystem.shop.ShopModels.CampaignInput;
import static com.example.adecosystem.shop.ShopModels.LinkStatus;
import static com.example.adecosystem.shop.ShopModels.PersonalizationRequest;
import static com.example.adecosystem.shop.ShopModels.Product;
import static com.example.adecosystem.shop.ShopModels.ProductInput;
import static com.example.adecosystem.shop.ShopModels.VisitorCode;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.CookieValue;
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
class ShopController {
    private static final String BROWSE_COOKIE = "shop_browse";
    private final ShopService service;
    private final boolean secureCookies;

    ShopController(ShopService service, @Value("${SHOP_SECURE_COOKIES:false}") boolean secureCookies) {
        this.service = service;
        this.secureCookies = secureCookies;
    }

    @GetMapping("/api/products")
    List<Product> catalog() {
        return service.products(false);
    }

    @GetMapping("/api/products/{productId}")
    ResponseEntity<Product> product(@PathVariable String productId,
                                    @CookieValue(value = BROWSE_COOKIE, required = false) String existingCookie,
                                    HttpServletRequest request) {
        UUID existing = parseBrowseCookie(existingCookie);
        UUID browseKey = existing == null ? UUID.randomUUID() : existing;
        Product product = service.view(productId, browseKey);
        var response = ResponseEntity.ok().cacheControl(CacheControl.noStore());
        if (existing == null) {
            var cookie = ResponseCookie.from(BROWSE_COOKIE, browseKey.toString()).path("/").httpOnly(true)
                    .secure(secureCookies || request.isSecure()).sameSite("Lax").maxAge(Duration.ofDays(30)).build();
            response.header(HttpHeaders.SET_COOKIE, cookie.toString());
        }
        return response.body(product);
    }

    @GetMapping({"/health", "/api/health", "/actuator/health"})
    ResponseEntity<Map<String, String>> health() {
        try {
            if (service.ready()) {
                return ResponseEntity.ok(Map.of("status", "UP"));
            }
        } catch (DataAccessException ignored) {
            // Return readiness without exposing database internals.
        }
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("status", "DOWN"));
    }

    @PostMapping("/api/products/{productId}/ad-arrival")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void adArrival(@PathVariable String productId, @RequestBody Arrival input) {
        if (input == null || input.token() == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        service.confirmArrival(productId, input.token());
    }

    record Arrival(UUID token) {}

    @GetMapping("/api/csrf")
    ResponseEntity<Map<String, String>> csrf(CsrfToken csrf) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(Map.of("token", csrf.getToken(), "headerName", csrf.getHeaderName()));
    }

    @GetMapping("/api/merchant/session")
    Map<String, String> merchant(Authentication authentication) {
        return Map.of("username", authentication.getName(), "role", "MERCHANT");
    }

    @PostMapping("/api/ad-personalization/code")
    ResponseEntity<VisitorCode> visitorCode(@CookieValue(value = BROWSE_COOKIE, required = false) String cookie,
                                            @RequestBody @Valid PersonalizationRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.issueVisitorCode(
                existingBrowseKey(cookie), request.mediaMemberId()));
    }

    @PostMapping("/api/ad-personalization/revoke")
    ResponseEntity<LinkStatus> revokeVisitorLinks(@CookieValue(value = BROWSE_COOKIE, required = false) String cookie) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.revokeVisitorLinks(existingBrowseKey(cookie)));
    }

    @GetMapping("/api/merchant/products")
    List<Product> merchantProducts() {
        return service.products(true);
    }

    @PostMapping("/api/merchant/products")
    @ResponseStatus(HttpStatus.CREATED)
    Product createProduct(@RequestBody @Valid ProductInput input) {
        return service.create(input);
    }

    @PutMapping("/api/merchant/products/{id}")
    Product updateProduct(@PathVariable String id, @RequestBody @Valid ProductInput input) {
        return service.update(id, input);
    }

    @DeleteMapping("/api/merchant/products/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void archiveProduct(@PathVariable String id) {
        service.archive(id);
    }

    @GetMapping("/api/merchant/campaigns")
    List<CampaignDraft> merchantCampaigns() {
        return service.campaigns();
    }

    @PostMapping("/api/merchant/campaigns")
    @ResponseStatus(HttpStatus.CREATED)
    CampaignDraft createCampaign(@RequestBody @Valid CampaignInput input) {
        return service.createCampaign(input);
    }

    @PutMapping("/api/merchant/campaigns/{id}")
    CampaignDraft updateCampaign(@PathVariable UUID id, @RequestBody @Valid CampaignInput input) {
        return service.updateCampaign(id, input);
    }

    @PostMapping("/api/merchant/campaigns/{id}/revision")
    @ResponseStatus(HttpStatus.CREATED)
    CampaignDraft reviseCampaign(@PathVariable UUID id, @RequestBody @Valid CampaignInput input) {
        return service.reviseCampaign(id, input);
    }

    @PostMapping("/api/merchant/campaigns/{id}/submit")
    CampaignDraft submitCampaign(@PathVariable UUID id) {
        return service.submit(id);
    }

    @PostMapping("/api/merchant/campaigns/{id}/refresh")
    CampaignDraft refreshCampaign(@PathVariable UUID id) {
        return service.refreshStatus(id);
    }

    private UUID parseBrowseCookie(String value) {
        if (value != null && value.length() == 36) {
            try {
                return UUID.fromString(value);
            } catch (IllegalArgumentException ignored) {
                return null;
            }
        }
        return null;
    }

    private UUID existingBrowseKey(String cookie) {
        UUID browseKey = parseBrowseCookie(cookie);
        if (browseKey == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请先打开一个商品详情，再设置广告个性化");
        }
        return browseKey;
    }
}

