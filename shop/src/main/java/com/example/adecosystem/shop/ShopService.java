package com.example.adecosystem.shop;

import static com.example.adecosystem.shop.ShopModels.BrowseEvent;
import static com.example.adecosystem.shop.ShopModels.CampaignDraft;
import static com.example.adecosystem.shop.ShopModels.CampaignInput;
import static com.example.adecosystem.shop.ShopModels.CampaignSubmission;
import static com.example.adecosystem.shop.ShopModels.LinkStatus;
import static com.example.adecosystem.shop.ShopModels.Product;
import static com.example.adecosystem.shop.ShopModels.ProductInput;
import static com.example.adecosystem.shop.ShopModels.VisitorCode;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

@Service
class ShopService {
  private final ProductDao products;
  private final BrowseOutboxDao events;
  private final CampaignDao campaigns;
  private final PlatformClient platform;

  ShopService(
      ProductDao products, BrowseOutboxDao events, CampaignDao campaigns, PlatformClient platform) {
    this.products = products;
    this.events = events;
    this.campaigns = campaigns;
    this.platform = platform;
  }

  List<Product> products(boolean includeInactive) {
    return products.list(includeInactive);
  }

  Product view(String id, UUID browseKey) {
    Product product = product(id, false);
    events.enqueue(
        new BrowseEvent(
            UUID.randomUUID(), browseKey, product.productId(), product.topicId(), Instant.now()));
    return product;
  }

  Product create(ProductInput input) {
    String image = image(input.imageUrl());
    if (!products.insert(input, image)) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, "商品编号已存在");
    }
    return product(input.productId(), true);
  }

  void confirmArrival(String productId, UUID token) {
    product(productId, false);
    try {
      platform.confirmArrival(productId, token);
    } catch (RestClientException unavailable) {
      throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
    }
  }

  Product update(String id, ProductInput input) {
    if (!id.equals(input.productId())) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "商品编号须与当前商品一致");
    }
    if (!products.update(input, image(input.imageUrl()))) {
      throw missingProduct();
    }
    return product(id, true);
  }

  void archive(String id) {
    if (!products.archive(id)) {
      throw missingProduct();
    }
  }

  boolean ready() {
    return products.ready();
  }

  List<CampaignDraft> campaigns() {
    return campaigns.list();
  }

  CampaignDraft createCampaign(CampaignInput input) {
    UUID id = UUID.randomUUID();
    campaigns.insert(submission(id, input));
    return campaign(id);
  }

  CampaignDraft updateCampaign(UUID id, CampaignInput input) {
    if (!campaigns.updateDraft(submission(id, input))) {
      campaign(id);
      throw new ResponseStatusException(HttpStatus.CONFLICT, "只有未提交的广告草稿可以直接编辑");
    }
    return campaign(id);
  }

  CampaignDraft reviseCampaign(UUID id, CampaignInput input) {
    if (!"REJECTED".equals(refreshStatus(id).status())) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, "只有被驳回的广告可以创建修改稿");
    }
    return createCampaign(input);
  }

  private CampaignSubmission submission(UUID id, CampaignInput input) {
    Product product = product(input.productId(), false);
    if (!input.endsAt().isAfter(input.startsAt()) || !input.endsAt().isAfter(Instant.now())) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "投放结束时间须晚于开始时间和当前时间");
    }
    String asset = address(input.assetUrl(), false);
    String landing = address(input.landingUrl(), false);
    return new CampaignSubmission(
        id,
        product.productId(),
        product.topicId(),
        input.title(),
        input.creativeType(),
        asset,
        landing,
        input.budgetCents(),
        input.startsAt(),
        input.endsAt());
  }

  CampaignDraft submit(UUID id) {
    campaigns.freezeForSubmission(id);
    CampaignDraft draft = campaign(id);
    if (draft.campaignId() == null) {
      try {
        campaigns.submitted(id, platform.submit(draft.submission()));
      } catch (RestClientResponseException e) {
        if (e.getStatusCode().value() == 400 || e.getStatusCode().value() == 422) {
          campaigns.restoreDraft(id);
          throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "平台未接收广告，请核对主题、预算和投放时间");
        }
        throw platformUnavailable();
      } catch (RestClientException e) {
        throw platformUnavailable();
      }
    }
    return campaign(id);
  }

  CampaignDraft refreshStatus(UUID id) {
    CampaignDraft draft = campaign(id);
    if (draft.campaignId() != null) {
      try {
        campaigns.refreshStatus(id, platform.status(draft.campaignId()));
      } catch (RestClientException e) {
        throw platformUnavailable();
      }
    }
    return campaign(id);
  }

  VisitorCode issueVisitorCode(UUID browseKey, String mediaMemberId) {
    try {
      return platform.issueVisitorCode(browseKey, mediaMemberId);
    } catch (RestClientException error) {
      throw platformUnavailable();
    }
  }

  LinkStatus revokeVisitorLinks(UUID browseKey) {
    try {
      return platform.revokeVisitorLinks(browseKey);
    } catch (RestClientException error) {
      throw platformUnavailable();
    }
  }

  private String image(String value) {
    return value == null || value.isBlank() ? "" : address(value, true);
  }

  private String address(String value, boolean allowSiteMedia) {
    try {
      URI uri = URI.create(value);
      if (allowSiteMedia && uri.getRawAuthority() == null && value.matches("/media/[\\w.-]+")) {
        return uri.toASCIIString();
      }
      if (uri.getHost() != null
          && uri.getUserInfo() == null
          && ("http".equalsIgnoreCase(uri.getScheme())
              || "https".equalsIgnoreCase(uri.getScheme()))) {
        return uri.toASCIIString();
      }
    } catch (IllegalArgumentException ignored) {
      // Report the same validation error for malformed and unsupported addresses.
    }
    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "素材与落地页须使用有效的 HTTP 或 HTTPS 地址");
  }

  private Product product(String id, boolean includeInactive) {
    return products.find(id, includeInactive).orElseThrow(this::missingProduct);
  }

  private CampaignDraft campaign(UUID id) {
    return campaigns.find(id).orElseThrow(this::missingCampaign);
  }

  private ResponseStatusException missingCampaign() {
    return new ResponseStatusException(HttpStatus.NOT_FOUND, "找不到广告草稿");
  }

  private ResponseStatusException missingProduct() {
    return new ResponseStatusException(HttpStatus.NOT_FOUND, "找不到商品");
  }

  private ResponseStatusException platformUnavailable() {
    return new ResponseStatusException(HttpStatus.BAD_GATEWAY, "广告平台暂未确认请求，请稍后重试");
  }
}
