CREATE TABLE IF NOT EXISTS shop_products (
    product_id VARCHAR(70) PRIMARY KEY,
    topic_id VARCHAR(70) NOT NULL,
    name VARCHAR(120) NOT NULL,
    category VARCHAR(40) NOT NULL,
    description VARCHAR(600) NOT NULL,
    price_cents INTEGER NOT NULL CHECK (price_cents >= 0),
    image_url VARCHAR(600) NOT NULL DEFAULT '',
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS shop_browse_outbox (
    event_id UUID PRIMARY KEY,
    browse_key UUID NOT NULL,
    product_id VARCHAR(70) NOT NULL,
    topic_id VARCHAR(70) NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    sent_at TIMESTAMPTZ,
    failed_at TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS shop_outbox_pending_idx ON shop_browse_outbox (next_attempt_at)
WHERE sent_at IS NULL AND failed_at IS NULL;

CREATE TABLE IF NOT EXISTS shop_campaigns (
    submission_id UUID PRIMARY KEY,
    product_id VARCHAR(70) NOT NULL REFERENCES shop_products(product_id),
    topic_id VARCHAR(70) NOT NULL,
    title VARCHAR(120) NOT NULL,
    creative_type VARCHAR(10) NOT NULL CHECK (creative_type IN ('IMAGE', 'VIDEO')),
    asset_url VARCHAR(600) NOT NULL,
    landing_url VARCHAR(600) NOT NULL,
    budget_cents INTEGER NOT NULL CHECK (budget_cents >= 1),
    starts_at TIMESTAMPTZ NOT NULL,
    ends_at TIMESTAMPTZ NOT NULL CHECK (ends_at > starts_at),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    platform_campaign_id VARCHAR(128),
    status VARCHAR(30) NOT NULL DEFAULT 'DRAFT',
    rejection_reason TEXT
);

INSERT INTO shop_products (product_id, topic_id, name, category, description, price_cents, image_url)
VALUES
    ('backpack', 'backpack', '山野轻量登山背包', '户外装备', '适合周末徒步和日常通勤的轻量背包。分区收纳，取用方便。', 24900, '/media/backpack.webp'),
    ('trekking-pole', 'trekking-pole', '折叠登山杖', '户外装备', '三段伸缩设计，配防滑握把。适合上坡、下坡及碎石路。', 12900, '/media/trekking-pole.webp'),
    ('water-bottle', 'water-bottle', '户外保温水壶', '户外装备', '便于随身携带的耐用水壶，拧紧瓶盖即可收进背包侧袋。', 7900, '/media/water-bottle.webp'),
    ('earbuds', 'earbuds', '无线蓝牙耳机', '数码配件', '入耳式蓝牙耳机，附便携充电盒。适合通勤和轻运动。', 29900, '/media/earbuds.webp'),
    ('earbud-case', 'earbud-case', '耳机便携保护套', '数码配件', '柔软外壳保护充电盒，挂扣可固定在背包上。', 3900, '/media/earbud-case.webp')
ON CONFLICT (product_id) DO NOTHING;
