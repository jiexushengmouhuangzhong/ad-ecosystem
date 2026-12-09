CREATE TABLE IF NOT EXISTS publisher_account (
    username varchar(80) PRIMARY KEY,
    password_hash varchar(72) NOT NULL
);

CREATE TABLE IF NOT EXISTS site_video (
    id varchar(80) PRIMARY KEY,
    title varchar(100) NOT NULL,
    description varchar(350) NOT NULL,
    creator varchar(80) NOT NULL,
    topic_id varchar(60) NOT NULL,
    asset_url varchar(600) NOT NULL,
    poster_url varchar(600),
    position integer NOT NULL CHECK (position >= 0),
    published boolean NOT NULL DEFAULT false,
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS video_delivery (
    delivery_id varchar(100) PRIMARY KEY,
    viewer_id uuid NOT NULL,
    issued_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS video_ad_event (
    delivery_id varchar(100) NOT NULL REFERENCES video_delivery (delivery_id),
    event_type varchar(12) NOT NULL CHECK (event_type IN ('IMPRESSION', 'CLICK')),
    occurred_at timestamptz NOT NULL,
    status varchar(20) NOT NULL DEFAULT 'PENDING',
    attempts integer NOT NULL DEFAULT 0,
    next_attempt_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (delivery_id, event_type)
);

CREATE INDEX IF NOT EXISTS video_event_outbox_due_idx ON video_ad_event (next_attempt_at) WHERE status = 'PENDING';

CREATE TABLE IF NOT EXISTS video_site_initialization (seed_version integer PRIMARY KEY);

WITH initial AS (
    INSERT INTO video_site_initialization (seed_version) VALUES (1)
    ON CONFLICT DO NOTHING RETURNING seed_version
)
INSERT INTO site_video (id,title,description,creator,topic_id,asset_url,poster_url,position,published)
SELECT defaults.* FROM (VALUES
    ('river-first-light','等一阵晨风','河谷的第一束光，把清晨留给自己。','阿野的周末','water-bottle','/media/river.webm','/media/river.jpg',10,true),
    ('ridge-walk','风在山脊上','放慢脚步，顺着山线再多走一段。','山岚记录','trekking-pole','/media/ridge.webm','/media/ridge.jpg',20,true),
    ('backpack-trail','一个背包去远一点','把一日徒步的东西都装进背包，再出发。','阿野的周末','backpack','/media/backpack.webm','/media/backpack.jpg',30,true),
    ('city-headphones','收起城市的杂音','傍晚回家的路，给自己留一段安静。','小满散步','earbuds','/media/city.webm','/media/city.jpg',40,true)
) AS defaults WHERE EXISTS (SELECT 1 FROM initial)
ON CONFLICT (id) DO NOTHING;
