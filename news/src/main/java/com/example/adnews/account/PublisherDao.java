package com.example.adnews.account;

import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class PublisherDao {
    private final JdbcClient jdbc;

    public PublisherDao(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<String> passwordHash(String username) {
        return jdbc.sql("SELECT password_hash FROM publisher_accounts WHERE username = :username")
                .param("username", username).query(String.class).optional();
    }

    public void savePublisher(String username, String hash) {
        jdbc.sql("""
                INSERT INTO publisher_accounts (username, password_hash) VALUES (:username, :hash)
                ON CONFLICT (username) DO UPDATE SET password_hash = EXCLUDED.password_hash
                """).param("username", username).param("hash", hash).update();
    }
}
