package com.example.adnews.article;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class ArticleDao {
    private static final RowMapper<Article> ARTICLE_ROW = (rs, row) -> new Article(
            rs.getString("slug"), rs.getString("title"), rs.getString("summary"), rs.getString("body"),
            rs.getString("category"), rs.getString("topic_id"), rs.getString("image_url"),
            rs.getBoolean("published"), rs.getObject("created_at", OffsetDateTime.class).toInstant());
    private final JdbcClient jdbc;

    public ArticleDao(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<Article> publishedArticles() {
        return jdbc.sql("SELECT * FROM articles WHERE published ORDER BY created_at DESC, slug")
                .query(ARTICLE_ROW).list();
    }

    public Optional<Article> publishedArticle(String slug) {
        return jdbc.sql("SELECT * FROM articles WHERE slug = :slug AND published")
                .param("slug", slug).query(ARTICLE_ROW).optional();
    }

    public List<Article> allArticles() {
        return jdbc.sql("SELECT * FROM articles ORDER BY created_at DESC, slug").query(ARTICLE_ROW).list();
    }

    public Optional<Article> create(ArticleDraft draft) {
        return jdbc.sql("""
                INSERT INTO articles (slug, title, summary, body, category, topic_id, image_url, published)
                VALUES (:slug, :title, :summary, :body, :category, :topicId, :imageUrl, :published)
                ON CONFLICT (slug) DO NOTHING RETURNING *
                """).paramSource(draft).query(ARTICLE_ROW).optional();
    }

    public Optional<Article> revise(ArticleDraft draft) {
        return jdbc.sql("""
                UPDATE articles
                SET title = :title, summary = :summary, body = :body, category = :category,
                    topic_id = :topicId, image_url = :imageUrl, published = :published, updated_at = now()
                WHERE slug = :slug
                RETURNING *
                """).paramSource(draft).query(ARTICLE_ROW).optional();
    }
}
