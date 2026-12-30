package cn.adlab.platform;

import static cn.adlab.platform.ConsoleService.*;

import java.security.Principal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
class ConsoleController {
  private final ConsoleService service;

  ConsoleController(ConsoleService service) {
    this.service = service;
  }

  @GetMapping("/health")
  Map<String, String> health() {
    return service.health();
  }

  @GetMapping("/csrf")
  Map<String, String> csrf(CsrfToken token) {
    return Map.of("token", token.getToken(), "headerName", token.getHeaderName());
  }

  @GetMapping("/me")
  Me me(Principal actor) {
    return service.me(actor.getName());
  }

  @GetMapping("/admin/campaigns")
  List<Map<String, Object>> allCampaigns() {
    return service.allCampaigns();
  }

  @PostMapping("/admin/campaigns/{id}/review")
  void review(@PathVariable UUID id, @RequestBody Decision decision) {
    service.review(id, decision);
  }

  @GetMapping("/advertiser/campaigns")
  List<Map<String, Object>> myCampaigns(Principal actor) {
    return service.myCampaigns(actor.getName());
  }

  @PostMapping("/advertiser/campaigns/{id}/state")
  void state(Principal actor, @PathVariable UUID id, @RequestBody Decision decision) {
    service.state(actor.getName(), id, decision);
  }

  @GetMapping("/admin/members")
  Object memberList() {
    return service.memberList();
  }

  @PostMapping("/admin/members")
  void newMember(@RequestBody NewMember data) {
    service.newMember(data);
  }

  @PostMapping("/admin/members/{id}/enabled")
  void setMember(@PathVariable String id, @RequestBody Enabled body) {
    service.setMember(id, body);
  }

  @PostMapping("/admin/accounts")
  void createAccount(@RequestBody NewAccount data) {
    service.createAccount(data);
  }

  @GetMapping("/admin/topics")
  Object topics() {
    return service.topics();
  }

  @PostMapping("/admin/topics")
  void createTopic(@RequestBody NewTopic data) {
    service.createTopic(data);
  }

  @GetMapping("/admin/related")
  List<Map<String, Object>> related(@RequestParam String topic) {
    return service.related(topic);
  }

  @GetMapping("/admin/preview-slots")
  List<Map<String, Object>> previewSlots() {
    return service.previewSlots();
  }

  @GetMapping("/admin/ad-preview")
  ResponseEntity<Preview> preview(@RequestParam String topic, @RequestParam String slot) {
    return service.preview(topic, slot).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
  }

  @GetMapping("/admin/interests")
  List<Map<String, Object>> interests() {
    return service.interests();
  }

  @PostMapping("/admin/interests")
  void interest(@RequestBody Interest data) {
    service.interest(data);
  }

  @GetMapping("/publisher/slots")
  List<Map<String, Object>> slots(Principal actor) {
    return service.slots(actor.getName());
  }

  @PostMapping("/publisher/slots")
  void addSlot(Principal actor, @RequestBody NewSlot data) {
    service.addSlot(actor.getName(), data);
  }

  @PostMapping("/publisher/slots/{id}/enabled")
  void setSlot(Principal actor, @PathVariable String id, @RequestBody Enabled data) {
    service.setSlot(actor.getName(), id, data);
  }

  @GetMapping({"/advertiser/report", "/publisher/report"})
  Report report(
      Principal actor,
      @RequestParam(required = false) LocalDate from,
      @RequestParam(required = false) LocalDate to,
      @RequestParam(required = false) UUID campaignId,
      @RequestParam(required = false) List<UUID> campaignIds,
      @RequestParam(defaultValue = "") String mediaId,
      @RequestParam(defaultValue = "") String slotId) {
    if (campaignIds != null && campaignId != null) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请使用一种广告筛选方式");
    }
    List<UUID> selection = campaignIds != null ? campaignIds : campaignId == null ? List.of() : List.of(campaignId);
    return service.report(actor.getName(), from, to, selection, mediaId, slotId);
  }

  @GetMapping({"/advertiser/report-filters", "/publisher/report-filters"})
  List<Map<String, Object>> reportFilters(Principal actor) {
    return service.reportFilters(actor.getName());
  }

  @ExceptionHandler(DuplicateKeyException.class)
  @ResponseStatus(HttpStatus.CONFLICT)
  Map<String, String> duplicate() {
    return Map.of("message", "该编号或凭证已存在");
  }
}
