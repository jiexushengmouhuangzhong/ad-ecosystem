package com.example.adnews.article;

import com.example.adnews.web.WebLinks;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ArticleService {
    private final ArticleDao articles;

    public ArticleService(ArticleDao articles) {
        this.articles = articles;
    }

    public List<Article> publicList() {
        return articles.publishedArticles();
    }

    public Article publicArticle(String slug) {
        return articles.publishedArticle(slug)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "文章未发布或不存在。"));
    }

    public List<Article> editorialList() {
        return articles.allArticles();
    }

    public Article create(ArticleDraft draft) {
        checkImage(draft.imageUrl());
        return articles.create(draft)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "该文章路径已存在。"));
    }

    public Article revise(String slug, ArticleDraft draft) {
        if (!slug.equals(draft.slug())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "编辑时须保留文章路径。");
        }
        checkImage(draft.imageUrl());
        return articles.revise(draft)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "文章不存在。"));
    }

    private void checkImage(String imageUrl) {
        if (!imageUrl.isEmpty() && !imageUrl.matches("/media/[a-zA-Z0-9_.-]+") && WebLinks.absolute(imageUrl).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请输入有效的图片地址。");
        }
    }
}
