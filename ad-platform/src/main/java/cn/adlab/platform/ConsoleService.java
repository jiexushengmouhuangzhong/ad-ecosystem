package cn.adlab.platform;

import static cn.adlab.platform.PlatformService.*;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
class ConsoleService {
  private static final ZoneId REPORT_ZONE = ZoneId.of("Asia/Shanghai");

  record Report(LocalDate from, LocalDate to, List<Map<String, Object>> rows) {}

  record Me(String username, String role, String memberId) {}

  record Enabled(Boolean enabled) {}

  record Decision(String action, String reason) {}

  record NewMember(String id, String name, String kind, String token) {}

  record NewAccount(String username, String password, String memberId) {}

  record NewTopic(String id, String name) {}

  record NewSlot(String id, String name, String creativeType) {}

  record Preview(UUID id, String title, String creativeType, String topicId, String reason, long together) {}

  record Interest(String memberId, String browseKey, String topicId) {}

  private final MemberDao members;
  private final CampaignDao campaigns;
  private final MeasurementDao measurement;
  private final VisitorDao visitors;
  private final PlatformService service;
  private final PasswordEncoder encoder;

  ConsoleService(
      MemberDao members,
      CampaignDao campaigns,
      MeasurementDao measurement,
      VisitorDao visitors,
      PlatformService service,
      PasswordEncoder encoder) {
    this.members = members;
    this.campaigns = campaigns;
    this.measurement = measurement;
    this.visitors = visitors;
    this.service = service;
    this.encoder = encoder;
  }

  Map<String, String> health() {
    members.ping();
    return Map.of("status", "UP", "site", "ad-platform");
  }

  Me me(String username) {
    var account = account(username);
    return new Me(account.username(), account.role(), account.memberId());
  }

  List<Map<String, Object>> allCampaigns() {
    return campaigns.list("");
  }

  void review(UUID id, Decision d) {
    check("APPROVE".equals(d.action()) || "REJECT".equals(d.action()), "审核操作无效");
    boolean approve = "APPROVE".equals(d.action());
    check(approve || text(d.reason(), 500), "请填写驳回原因");
    conflict(
        campaigns.change(
            id,
            "",
            "PENDING",
            "PENDING",
            approve ? "APPROVED" : "REJECTED",
            approve ? null : d.reason()));
  }

  List<Map<String, Object>> myCampaigns(String username) {
    return campaigns.list(account(username).memberId());
  }

  void state(String username, UUID id, Decision d) {
    String member = activeMember(username);
    check("ACTIVATE".equals(d.action()) || "PAUSE".equals(d.action()), "投放操作无效");
    if ("ACTIVATE".equals(d.action()))
      conflict(campaigns.change(id, member, "APPROVED", "PAUSED", "ACTIVE", null));
    else conflict(campaigns.change(id, member, "ACTIVE", "ACTIVE", "PAUSED", null));
  }

  Object memberList() {
    return members.list();
  }

  void newMember(NewMember data) {
    check(
        identifier(data.id())
            && text(data.name(), 100)
            && ("SHOP".equals(data.kind()) || "MEDIA".equals(data.kind()))
            && text(data.token(), 128)
            && data.token().length() >= 24,
        "会员字段无效，接口密钥至少 24 字符");
    members.add(data.id(), data.name(), data.kind(), PlatformSecurity.hash(data.token()), false);
  }

  void setMember(String id, Enabled body) {
    check(body.enabled() != null, "请选择状态");
    missing(members.setEnabled(id, body.enabled()));
  }

  void createAccount(NewAccount d) {
    check(
        identifier(d.username())
            && identifier(d.memberId())
            && PlatformSecurity.validPassword(d.password()),
        "账号或密码格式无效");
    var member =
        members
            .byId(d.memberId())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    members.addAccount(
        d.username(),
        encoder.encode(d.password()),
        member.kind().equals("SHOP") ? "ADVERTISER" : "PUBLISHER",
        member.id(),
        false);
  }

  Object topics() {
    return members.topics();
  }

  void createTopic(NewTopic d) {
    check(identifier(d.id()) && text(d.name(), 100), "主题编号或名称无效");
    members.addTopic(d.id(), d.name());
  }

  List<Map<String, Object>> related(String topic) {
    return service.related(topic);
  }

  List<Map<String, Object>> previewSlots() {
    return members.previewSlots();
  }

  Optional<Preview> preview(String topic, String slot) {
    return service.preview(slot, topic).map(ad -> new Preview(ad.id(), ad.title(), ad.creativeType(), ad.topicId(),
        switch (ad.priority()) {
          case 1 -> "RELATED";
          case 2 -> "CONTEXT";
          default -> "DEFAULT";
        }, ad.together()));
  }

  List<Map<String, Object>> interests() {
    return visitors.active();
  }

  void interest(Interest d) {
    check(identifier(d.memberId()) && text(d.browseKey(), 128), "访客标识无效");
    if (d.topicId() != null) service.topic(d.topicId());
    missing(visitors.edit(d.memberId(), d.browseKey(), d.topicId()));
  }

  List<Map<String, Object>> slots(String username) {
    return measurement.revenue(account(username).memberId());
  }

  void addSlot(String username, NewSlot d) {
    check(identifier(d.id()) && text(d.name(), 100) && creativeType(d.creativeType()), "广告位字段无效");
    members.addSlot(d.id(), activeMember(username), d.name(), d.creativeType(), false);
  }

  void setSlot(String username, String id, Enabled d) {
    check(d.enabled() != null, "请选择状态");
    missing(members.setSlot(id, activeMember(username), d.enabled()));
  }

  Report report(
      String username, LocalDate from, LocalDate to, List<UUID> campaigns, String media, String slot) {
    var account = account(username);
    LocalDate end = to == null ? LocalDate.now(REPORT_ZONE) : to;
    LocalDate start = from == null ? end.minusDays(6) : from;
    check(!start.isAfter(end) && !start.isBefore(end.minusDays(30)), "请选择 1 到 31 天的对账范围");
    check(campaigns.size() <= 100, "最多选择 100 条广告");
    check(
        (media.isEmpty() || identifier(media)) && (slot.isEmpty() || identifier(slot)),
        "媒体或广告位编号无效");
    return new Report(
        start,
        end,
        measurement.report(
            account.memberId(),
            account.role().equals("ADVERTISER"),
            start.atStartOfDay(REPORT_ZONE).toOffsetDateTime(),
            end.plusDays(1).atStartOfDay(REPORT_ZONE).toOffsetDateTime(),
            campaigns,
            media,
            slot));
  }

  List<Map<String, Object>> reportFilters(String username) {
    var account = account(username);
    return measurement.reportFilters(account.memberId(), account.role().equals("ADVERTISER"));
  }

  private MemberDao.Account account(String username) {
    return members
        .account(username)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
  }

  private String activeMember(String username) {
    String id = account(username).memberId();
    if (members.byId(id).filter(PartnerContracts.Member::enabled).isEmpty())
      throw new ResponseStatusException(HttpStatus.FORBIDDEN, "该会员已停用");
    return id;
  }

  private void missing(boolean changed) {
    if (!changed) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
  }

  private void conflict(boolean changed) {
    if (!changed) throw new ResponseStatusException(HttpStatus.CONFLICT, "广告状态已变化或不属于当前会员");
  }
}
