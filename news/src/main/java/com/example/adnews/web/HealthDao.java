package com.example.adnews.web;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class HealthDao {
    private final JdbcClient jdbc;

    public HealthDao(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void check() {
        jdbc.sql("SELECT 1").query(Integer.class).single();
    }
}
