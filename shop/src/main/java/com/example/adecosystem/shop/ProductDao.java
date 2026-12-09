package com.example.adecosystem.shop;

import static com.example.adecosystem.shop.ShopModels.Product;
import static com.example.adecosystem.shop.ShopModels.ProductInput;

import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class ProductDao {
    private static final String SELECT = """
            SELECT product_id AS "productId", topic_id AS "topicId", name, category, description,
                   price_cents AS "priceCents", image_url AS "imageUrl", enabled
              FROM shop_products
            """;
    private final JdbcClient jdbc;

    ProductDao(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    List<Product> list(boolean includeInactive) {
        return jdbc.sql(SELECT + " WHERE (:includeInactive OR enabled) ORDER BY created_at, product_id")
                .param("includeInactive", includeInactive).query(Product.class).list();
    }

    Optional<Product> find(String id, boolean includeInactive) {
        return jdbc.sql(SELECT + " WHERE product_id = :id AND (:includeInactive OR enabled)")
                .param("id", id).param("includeInactive", includeInactive).query(Product.class).optional();
    }

    boolean insert(ProductInput input, String imageUrl) {
        return values(jdbc.sql("""
                INSERT INTO shop_products (product_id, topic_id, name, category, description, price_cents, image_url, enabled)
                VALUES (:id, :topic, :name, :category, :description, :price, :imageUrl, :enabled)
                ON CONFLICT (product_id) DO NOTHING
                """), input, imageUrl).update() == 1;
    }

    boolean update(ProductInput input, String imageUrl) {
        return values(jdbc.sql("""
                UPDATE shop_products SET topic_id = :topic, name = :name, category = :category,
                    description = :description, price_cents = :price, image_url = :imageUrl, enabled = :enabled
                WHERE product_id = :id
                """), input, imageUrl).update() == 1;
    }

    boolean archive(String id) {
        return jdbc.sql("UPDATE shop_products SET enabled = FALSE WHERE product_id = :id")
                .param("id", id).update() == 1;
    }

    boolean ready() {
        return jdbc.sql("SELECT 1").query(Integer.class).single() == 1;
    }

    private JdbcClient.StatementSpec values(JdbcClient.StatementSpec statement, ProductInput input, String imageUrl) {
        return statement.param("id", input.productId()).param("topic", input.topicId()).param("name", input.name())
                .param("category", input.category()).param("description", input.description())
                .param("price", input.priceCents()).param("imageUrl", imageUrl).param("enabled", input.enabled());
    }
}
