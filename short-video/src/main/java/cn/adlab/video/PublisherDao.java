package cn.adlab.video;

import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class PublisherDao {
    private final JdbcClient jdbc;

    PublisherDao(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    Optional<String> passwordHash(String username) {
        return jdbc.sql("SELECT password_hash FROM publisher_account WHERE username = :username")
            .param("username", username).query(String.class).optional();
    }

    void createIfMissing(String username, String passwordHash) {
        jdbc.sql("""
            INSERT INTO publisher_account (username,password_hash) VALUES (:username,:passwordHash)
            ON CONFLICT (username) DO NOTHING
            """).param("username", username).param("passwordHash", passwordHash).update();
    }
}
