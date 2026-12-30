package cn.adlab.platform;

import static cn.adlab.platform.PartnerContracts.*;

import java.net.URI;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class PlatformService {
  private final CampaignDao campaigns;
  private final MeasurementDao measurement;
  private final MemberDao members;
  private final VisitorDao visitors;
  private final String shopOrigin;
  private final SecureRandom random = new SecureRandom();

  PlatformService(
      CampaignDao campaigns, MeasurementDao measurement, MemberDao members, VisitorDao visitors,
      @Value("${ADS_SHOP_PUBLIC_ORIGIN:}") String shopOrigin) {
    this.campaigns = campaigns;
    this.measurement = measurement;
    this.members = members;
    this.visitors = visitors;
    this.shopOrigin = shopOrigin.strip().replaceFirst("/+$", "");
  }

  Member authorize(String authorization, String kind, boolean requireEnabled) {
    if (authorization == null
        || !authorization.startsWith("Bearer ")
        || authorization.length() > 512) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
    Member member =
        members
            .byToken(PlatformSecurity.hash(authorization.substring(7)))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    if (!kind.equals(member.kind()) || (requireEnabled && !member.enabled()))
      throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    return member;
  }

  void browse(String member, Browse item) {
    check(
        item != null
            && text(item.eventId(), 128)
            && text(item.browseKey(), 128)
            && text(item.productId(), 128),
        "浏览事件字段无效");
    Instant now = Instant.now();
    check(item.occurredAt() != null && !item.occurredAt().isAfter(now.plusSeconds(60)), "浏览时间无效");
    topic(item.topicId());
    if (!item.occurredAt().isBefore(now.minus(Duration.ofDays(8))))
      measurement.browse(member, item);
  }

  Review submit(String member, Submission item) {
    check(
        item != null
            && text(item.submissionId(), 128)
            && text(item.productId(), 128)
            && text(item.title(), 160),
        "广告字段无效");
    topic(item.topicId());
    check(
        creativeType(item.creativeType()) && webUrl(item.assetUrl()) && webUrl(item.landingUrl()),
        "素材或页面地址无效");
    check(
        item.budgetCents() != null && item.budgetCents() >= 2 && item.budgetCents() <= 100_000_000,
        "预算至少 2 分");
    check(
        item.startsAt() != null && item.endsAt() != null && item.startsAt().isBefore(item.endsAt()),
        "投放时间无效");
    return campaigns.submit(member, item);
  }

  Review review(String member, UUID id) {
    return campaigns
        .find(member, id)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
  }

  @Transactional
  public Optional<Ad> request(String member, Request request) {
    check(request != null && text(request.slotId(), 100), "广告位无效");
    Slot slot =
        members
            .slot(member, request.slotId())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    if (!slot.enabled()) return Optional.empty();
    String context = text(request.topicId(), 100) ? request.topicId() : "";
    String interest =
        text(request.visitorAlias(), 100)
            ? visitors.interest(member, PlatformSecurity.hash(request.visitorAlias())).orElse("")
            : "";
    return select(slot, context, interest)
        .map(
            ad -> {
              UUID delivery = UUID.randomUUID();
              measurement.deliver(delivery, ad.id(), slot, tracksArrival(ad));
              return new Ad(
                  delivery, ad.id(), ad.title(), ad.creativeType(), ad.assetUrl(), ad.landingUrl());
            });
  }

  Optional<Candidate> preview(String slotId, String topicId) {
    topic(topicId);
    Slot slot = members.previewSlot(slotId)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    return select(slot, topicId, "");
  }

  private Optional<Candidate> select(Slot slot, String context, String interest) {
    if (!slot.enabled()) return Optional.empty();
    return campaigns.select(context, interest, slot.creativeType(), Instant.now().minus(Duration.ofDays(7)));
  }

  private boolean tracksArrival(Candidate ad) {
    URI landing = URI.create(ad.landingUrl());
    return shopOrigin.equalsIgnoreCase(landing.getScheme() + "://" + landing.getRawAuthority())
        && ("/products/" + ad.productId()).equals(landing.getPath());
  }

  @Transactional
  public String settle(String member, Event event) {
    check(
        event != null
            && event.deliveryId() != null
            && event.occurredAt() != null
            && ("CLICK".equals(event.eventType()) || "IMPRESSION".equals(event.eventType())),
        "广告事件无效");
    Receipt receipt =
        measurement
            .lockReceipt(event.deliveryId(), member)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    return settle(event, receipt);
  }

  @Transactional
  public ArrivalToken click(String member, UUID deliveryId) {
    Receipt receipt = measurement.lockReceipt(deliveryId, member)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    settle(new Event(deliveryId, "CLICK", Instant.now()), receipt);
    return new ArrivalToken(receipt.arrivalEligible() ? measurement.issueArrival(deliveryId, UUID.randomUUID()) : null);
  }

  void arrive(String member, Arrival arrival) {
    check(arrival != null && arrival.token() != null && text(arrival.productId(), 128), "到达事件无效");
    measurement.recordArrival(member, arrival);
  }

  private String settle(Event event, Receipt receipt) {
    if (measurement.exists(event.deliveryId(), event.eventType())) return "DUPLICATE";
    Instant now = Instant.now();
    check(
        !event.occurredAt().isBefore(receipt.createdAt().minusSeconds(5))
            && !event.occurredAt().isAfter(now.plusSeconds(30))
            && !event.occurredAt().isAfter(receipt.createdAt().plus(Duration.ofMinutes(30)))
            && !now.isAfter(receipt.createdAt().plus(Duration.ofHours(24))),
        "回执已过期或事件时间无效");
    int charge =
        event.eventType().equals("CLICK") ? receipt.clickCents() : receipt.impressionCents();
    boolean billed = campaigns.debit(receipt.campaignId(), charge);
    measurement.record(event, billed ? charge : 0);
    return billed ? "CHARGED" : "UNBILLED";
  }

  String issue(String member, LinkIssue request) {
    check(
        request != null && text(request.browseKey(), 128) && text(request.mediaMemberId(), 100),
        "授权参数无效");
    check(
        members
            .byId(request.mediaMemberId())
            .filter(m -> m.enabled() && m.kind().equals("MEDIA"))
            .isPresent(),
        "目标媒体无效");
    String code = randomToken(15);
    visitors.issue(
        member, request.browseKey(), request.mediaMemberId(), PlatformSecurity.hash(code));
    return code;
  }

  String redeem(String member, LinkRedeem request) {
    check(request != null && text(request.code(), 128), "授权码无效");
    String alias = randomToken(24);
    check(
        visitors.redeem(
            member, PlatformSecurity.hash(request.code()), PlatformSecurity.hash(alias)),
        "授权码已使用或过期");
    return alias;
  }

  void unlink(Member member, LinkRevoke request) {
    check(request != null, "授权参数无效");
    if (member.kind().equals("SHOP")) {
      check(text(request.browseKey(), 128), "浏览标识无效");
      visitors.revokeShop(member.id(), request.browseKey());
    } else {
      check(text(request.visitorAlias(), 128), "媒体标识无效");
      visitors.revokeMedia(member.id(), PlatformSecurity.hash(request.visitorAlias()));
    }
  }

  List<Map<String, Object>> related(String topic) {
    topic(topic);
    return measurement.related(topic, Instant.now().minus(Duration.ofDays(7)));
  }

  void topic(String id) {
    check(text(id, 100) && members.hasTopic(id), "主题不存在");
  }

  private String randomToken(int bytes) {
    byte[] data = new byte[bytes];
    random.nextBytes(data);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(data);
  }

  static boolean creativeType(String type) {
    return "IMAGE".equals(type) || "VIDEO".equals(type);
  }

  static boolean text(String s, int max) {
    return s != null && !s.isBlank() && s.length() <= max;
  }

  static boolean identifier(String s) {
    return s != null && s.matches("[a-z0-9][a-z0-9_-]{1,63}");
  }

  static boolean webUrl(String input) {
    if (!text(input, 2048)) return false;
    try {
      URI u = URI.create(input);
      return ("http".equalsIgnoreCase(u.getScheme()) || "https".equalsIgnoreCase(u.getScheme()))
          && u.getHost() != null
          && u.getUserInfo() == null;
    } catch (IllegalArgumentException e) {
      return false;
    }
  }

  static void check(boolean condition, String message) {
    if (!condition) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
  }
}
