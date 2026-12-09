package com.example.adnews.article;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ArticleDraft(
        @NotBlank @Pattern(regexp = "[a-z0-9]+(?:-[a-z0-9]+)*") @Size(max = 80) String slug,
        @NotBlank @Size(max = 120) String title,
        @NotBlank @Size(max = 240) String summary,
        @NotBlank @Size(max = 20_000) String body,
        @NotBlank @Size(max = 40) String category,
        @NotBlank @Pattern(regexp = "[a-z0-9]+(?:-[a-z0-9]+)*") @Size(max = 80) String topicId,
        @NotNull @Size(max = 500) String imageUrl,
        boolean published) {
}
