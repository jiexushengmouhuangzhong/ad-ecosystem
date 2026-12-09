package com.example.adnews.web;

import java.net.URI;
import java.util.Optional;

public final class WebLinks {
    private WebLinks() {
    }

    public static Optional<URI> absolute(String value) {
        if (value == null || value.length() > 2048) {
            return Optional.empty();
        }
        try {
            URI uri = URI.create(value);
            if (uri.getHost() != null && uri.getUserInfo() == null
                    && ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))) {
                return Optional.of(uri);
            }
        } catch (IllegalArgumentException invalid) {
            return Optional.empty();
        }
        return Optional.empty();
    }
}
