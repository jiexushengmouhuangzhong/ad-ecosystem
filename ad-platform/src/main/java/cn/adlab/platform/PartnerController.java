package cn.adlab.platform;

import static cn.adlab.platform.PartnerContracts.*;

import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/partner/v1")
class PartnerController {
  private final PlatformService service;

  PartnerController(PlatformService service) {
    this.service = service;
  }

  @PostMapping("/browse-events")
  Result browse(
      @RequestHeader(value = "Authorization", required = false) String token,
      @RequestBody Browse data) {
    service.browse(service.authorize(token, "SHOP", true).id(), data);
    return new Result("ACCEPTED");
  }

  @PostMapping("/campaigns")
  Review submit(
      @RequestHeader(value = "Authorization", required = false) String token,
      @RequestBody Submission data) {
    return service.submit(service.authorize(token, "SHOP", true).id(), data);
  }

  @GetMapping("/campaigns/{id}")
  Review review(
      @RequestHeader(value = "Authorization", required = false) String token,
      @PathVariable UUID id) {
    return service.review(service.authorize(token, "SHOP", false).id(), id);
  }

  @PostMapping("/ad-requests")
  ResponseEntity<Ad> request(
      @RequestHeader(value = "Authorization", required = false) String token,
      @RequestBody Request data) {
    return service
        .request(service.authorize(token, "MEDIA", true).id(), data)
        .map(ResponseEntity::ok)
        .orElseGet(() -> ResponseEntity.noContent().build());
  }

  @PostMapping("/ad-events")
  Result event(
      @RequestHeader(value = "Authorization", required = false) String token,
      @RequestBody Event data) {
    return new Result(service.settle(service.authorize(token, "MEDIA", false).id(), data));
  }

  @PostMapping("/ad-clicks/{deliveryId}")
  ResponseEntity<ArrivalToken> click(
      @RequestHeader(value = "Authorization", required = false) String token, @PathVariable UUID deliveryId) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore())
        .body(service.click(service.authorize(token, "MEDIA", false).id(), deliveryId));
  }

  @PostMapping("/product-arrivals")
  ResponseEntity<Void> arrival(
      @RequestHeader(value = "Authorization", required = false) String token, @RequestBody Arrival data) {
    service.arrive(service.authorize(token, "SHOP", true).id(), data);
    return ResponseEntity.noContent().build();
  }

  @PostMapping("/visitor-links")
  Code issue(
      @RequestHeader(value = "Authorization", required = false) String token,
      @RequestBody LinkIssue data) {
    return new Code(service.issue(service.authorize(token, "SHOP", true).id(), data));
  }

  @PostMapping("/visitor-links/redeem")
  Alias redeem(
      @RequestHeader(value = "Authorization", required = false) String token,
      @RequestBody LinkRedeem data) {
    return new Alias(service.redeem(service.authorize(token, "MEDIA", true).id(), data));
  }

  @PostMapping("/visitor-links/revoke")
  Result revoke(
      @RequestHeader(value = "Authorization", required = false) String token,
      @RequestParam String kind,
      @RequestBody LinkRevoke data) {
    PlatformService.check("SHOP".equals(kind) || "MEDIA".equals(kind), "会员类型无效");
    service.unlink(service.authorize(token, kind, false), data);
    return new Result("REVOKED");
  }
}
