package com.example.adecosystem.shop;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Component
class BrowseRelay {
    private static final Logger LOG = LoggerFactory.getLogger(BrowseRelay.class);
    private final BrowseOutboxDao outbox;
    private final PlatformClient platform;

    BrowseRelay(BrowseOutboxDao outbox, PlatformClient platform) {
        this.outbox = outbox;
        this.platform = platform;
    }

    @Scheduled(fixedDelayString = "${SHOP_OUTBOX_DELAY_MS:250}")
    void relay() {
        for (var pending : outbox.ready()) {
            var event = pending.event();
            try {
                platform.send(event);
                outbox.sent(event.eventId());
            } catch (RestClientResponseException error) {
                int status = error.getStatusCode().value();
                if (status == 400 || status == 422) {
                    outbox.rejected(event.eventId());
                    LOG.warn("Platform rejected browse event {} with HTTP {}", event.eventId(), status);
                } else {
                    outbox.retry(event.eventId(), pending.attempts());
                    break;
                }
            } catch (RestClientException error) {
                outbox.retry(event.eventId(), pending.attempts());
                break;
            }
        }
    }
}
