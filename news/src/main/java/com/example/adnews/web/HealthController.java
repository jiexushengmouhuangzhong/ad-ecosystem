package com.example.adnews.web;

import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class HealthController {
    private final HealthService healthService;

    public HealthController(HealthService healthService) {
        this.healthService = healthService;
    }

    @GetMapping({"/api/health", "/health"})
    ResponseEntity<Map<String, String>> health() {
        if (healthService.databaseReady()) {
            return ResponseEntity.ok(Map.of("service", "news", "status", "UP"));
        }
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Map.of("service", "news", "status", "DOWN"));
    }
}
