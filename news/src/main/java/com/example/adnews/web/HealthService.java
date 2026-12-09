package com.example.adnews.web;

import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

@Service
class HealthService {
    private final HealthDao database;

    HealthService(HealthDao database) {
        this.database = database;
    }

    boolean databaseReady() {
        try {
            database.check();
            return true;
        } catch (DataAccessException unavailable) {
            return false;
        }
    }
}
