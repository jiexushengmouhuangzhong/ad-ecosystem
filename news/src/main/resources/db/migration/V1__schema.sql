CREATE TABLE IF NOT EXISTS publisher_accounts (
    username varchar(80) PRIMARY KEY,
    password_hash varchar(100) NOT NULL
);

CREATE TABLE IF NOT EXISTS articles (
    slug varchar(80) PRIMARY KEY,
    title varchar(120) NOT NULL,
    summary varchar(240) NOT NULL,
    body text NOT NULL,
    category varchar(40) NOT NULL,
    topic_id varchar(80) NOT NULL,
    image_url varchar(500) NOT NULL,
    published boolean NOT NULL DEFAULT false,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS articles_public_order ON articles (created_at DESC, slug)
    WHERE published;

CREATE TABLE IF NOT EXISTS ad_deliveries (
    delivery_id varchar(128) PRIMARY KEY,
    article_slug varchar(80) NOT NULL,
    landing_url varchar(2048) NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS ad_event_outbox (
    delivery_id varchar(128) NOT NULL REFERENCES ad_deliveries (delivery_id),
    event_type varchar(12) NOT NULL CHECK (event_type IN ('IMPRESSION', 'CLICK')),
    occurred_at timestamptz NOT NULL DEFAULT now(),
    next_attempt_at timestamptz NOT NULL DEFAULT now(),
    attempts integer NOT NULL DEFAULT 0,
    state varchar(8) NOT NULL DEFAULT 'PENDING' CHECK (state IN ('PENDING', 'SENT', 'REJECTED')),
    result varchar(80),
    PRIMARY KEY (delivery_id, event_type)
);

CREATE INDEX IF NOT EXISTS ad_event_pending ON ad_event_outbox (next_attempt_at) WHERE state = 'PENDING';

INSERT INTO articles (slug, title, summary, body, category, topic_id, image_url, published, created_at) VALUES
('backpack-guide', '一只背包，装下山野的一天', '从背负到收纳，为周末轻徒步选一只恰到好处的背包。',
 '天刚亮时，山脊仍埋在薄雾里。走进山里之前，最值得花时间的准备往往很简单：弄明白今天会走多远，以及需要带什么。

对一天的徒步来说，一件防风层、足够的水、午餐、地图和基础急救包是常见的起点。选背包时先感受背带和腰带是否适合自己的体型。把更重的物品放在靠近背部的位置，走起来更稳。

地形和天气会改变你的清单。雨季提前安排防水袋，坡度大的路线可以考虑登山杖。出发前复核补水点与下撤路线，把可预见的变化留在计划里。',
 '户外', 'backpack', '/media/ridge.jpg', true, '2026-10-21 09:00:00+08'),
('trekking-poles', '把登山杖用在该用的地方', '什么时候带杖，什么时候收杖，取决于脚下这段路。',
 '想决定今天要不要带杖，先看路况。长下坡或者松软的碎石坡上，登山杖可以为节奏提供额外的支点。过需要抓握支撑的狭窄路段时，先把手空出来。

初次使用时，试着在平地把杖调到肘部大致弯曲九十度，再到坡路上小范围调整。遇到需要在路途中收杖的情况，提前了解背包外侧固定方式。',
 '户外', 'trekking-pole', '/media/ridge.jpg', true, '2026-10-18 09:00:00+08'),
('water-on-the-trail', '山路上的水，从哪里来', '看懂补给点、路线和天气，比选大容量水壶更重要。',
 '把补水点标在当天路线里，出发时根据距离和环境调整携带量。越炎热的天气，越值得预留时间和饮水。

选水壶时考虑是否容易在走路过程中取用。防漏、易清理、标注容量这些小细节，往往比外观更实用。',
 '户外', 'water-bottle', '', true, '2026-10-16 09:00:00+08'),
('earbuds-for-the-city', '通勤的一小块安静', '舒适、隔音和听得见环境声，哪些因素值得多试几次。',
 '耳机的佩戴体验因人而异。用平常的音量听几段熟悉的人声，戴着走动一会儿，观察耳机是否摩擦或者松动。

在地铁和办公室，可以尝试不同的降噪设置。走到道路边时，留意身边的交通和声音，把听音乐的便利和判断环境的需要一起考虑。',
 '数码', 'earbuds', '', true, '2026-10-13 09:00:00+08'),
('earbud-case', '耳机保护套怎么挑', '一颗小扣环和合适的开孔，会提高每天使用时的便利性。',
 '保护套最重要的是贴合。检查开盖时是否会卡住，充电口和指示灯能否正常使用。随身携带时也要看看扣环是否容易固定。

清理保护套前确认材质，定期擦拭进入边缘的灰尘，日常可以避免积垢影响开启。',
 '数码', 'earbud-case', '', true, '2026-10-09 09:00:00+08')
ON CONFLICT (slug) DO NOTHING;

