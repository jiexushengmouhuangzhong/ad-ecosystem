package cn.adlab.video;

import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class VideoDao {
    private static final String FIELDS = """
        id, title, description, creator, topic_id, asset_url, poster_url, position, published
        """;
    private final JdbcClient jdbc;

    VideoDao(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    boolean reachable() {
        return jdbc.sql("SELECT 1").query(Integer.class).single() == 1;
    }

    List<Video> published() {
        return jdbc.sql("SELECT " + FIELDS + " FROM site_video WHERE published ORDER BY position, id")
            .query(Video.class).list();
    }

    List<Video> all() {
        return jdbc.sql("SELECT " + FIELDS + " FROM site_video ORDER BY position, id")
            .query(Video.class).list();
    }

    Optional<Video> findPublished(String id) {
        return jdbc.sql("SELECT " + FIELDS + " FROM site_video WHERE id = :id AND published")
            .param("id", id).query(Video.class).optional();
    }

    void insert(Video video) {
        jdbc.sql("""
            INSERT INTO site_video (id,title,description,creator,topic_id,asset_url,poster_url,position,published)
            VALUES (:id,:title,:description,:creator,:topicId,:assetUrl,:posterUrl,:position,:published)
            """).paramSource(video).update();
    }

    boolean update(Video video) {
        return jdbc.sql("""
            UPDATE site_video SET title=:title,description=:description,creator=:creator,topic_id=:topicId,
            asset_url=:assetUrl,poster_url=:posterUrl,position=:position,published=:published WHERE id=:id
            """).paramSource(video).update() == 1;
    }

    boolean delete(String id) {
        return jdbc.sql("DELETE FROM site_video WHERE id = :id").param("id", id).update() == 1;
    }
}
