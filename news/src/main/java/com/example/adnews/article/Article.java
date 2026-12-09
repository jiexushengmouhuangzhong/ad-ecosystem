package com.example.adnews.article;

import java.time.Instant;

public record Article(
        String slug,
        String title,
        String summary,
        String body,
        String category,
        String topicId,
        String imageUrl,
        boolean published,
        Instant createdAt) {
}
