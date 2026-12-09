package com.example.adnews.article;

import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ArticleController {
    private final ArticleService articles;

    public ArticleController(ArticleService articles) {
        this.articles = articles;
    }

    @GetMapping("/api/articles")
    List<Article> publicList() {
        return articles.publicList();
    }

    @GetMapping("/api/articles/{slug}")
    Article publicArticle(@PathVariable String slug) {
        return articles.publicArticle(slug);
    }

    @GetMapping("/api/admin/articles")
    List<Article> editorialList() {
        return articles.editorialList();
    }

    @PostMapping("/api/admin/articles")
    @ResponseStatus(HttpStatus.CREATED)
    Article create(@Valid @RequestBody ArticleDraft draft) {
        return articles.create(draft);
    }

    @PutMapping("/api/admin/articles/{slug}")
    Article revise(@PathVariable String slug, @Valid @RequestBody ArticleDraft draft) {
        return articles.revise(slug, draft);
    }
}
