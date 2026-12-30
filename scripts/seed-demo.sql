SELECT pg_advisory_xact_lock(1302026);

DO $$ BEGIN
    IF NOT EXISTS (SELECT FROM account WHERE username='advertiser' AND member_id='shop')
       OR (SELECT count(*) FROM slot WHERE id IN ('news-detail','video-feed'))<>2 THEN
        RAISE EXCEPTION 'Start the local advertising platform before loading the demo';
    END IF;
    IF EXISTS (SELECT FROM account WHERE username='demo-digital' AND member_id IS DISTINCT FROM 'demo-13-digital') THEN
        RAISE EXCEPTION 'The demo-digital username belongs to another account';
    END IF;
END $$;

INSERT INTO member(id,name,kind,enabled,token_hash)
VALUES ('demo-13-digital','数码商家（演示）','SHOP',true,'local-demo-13-digital')
ON CONFLICT (id) DO NOTHING;

INSERT INTO account(username,password_hash,role,member_id)
SELECT 'demo-digital',password_hash,'ADVERTISER','demo-13-digital' FROM account WHERE username='advertiser'
ON CONFLICT (username) DO NOTHING;

CREATE TEMP TABLE demo_clock ON COMMIT DROP AS
SELECT now() AS moment, date_trunc('day',now(),'Asia/Shanghai') AS today;

INSERT INTO browse_event(member_id,event_id,browse_key,product_id,topic_id,occurred_at)
SELECT 'shop','demo-13-' || visitor || '-' || pick,'demo-13-visitor-' || visitor, product, product,
       today+(moment-today)/2-((visitor-1)%7)*interval '1 day'
FROM generate_series(1,200) AS visitors(visitor)
CROSS JOIN generate_series(1,3) AS picks(pick)
CROSS JOIN demo_clock
CROSS JOIN LATERAL (SELECT CASE
    WHEN visitor<=80 THEN CASE WHEN pick=2 THEN 'water-bottle' ELSE 'backpack' END
    WHEN visitor<=125 THEN CASE WHEN pick=2 THEN 'trekking-pole' ELSE 'backpack' END
    WHEN visitor<=170 THEN CASE WHEN pick=2 THEN 'earbud-case' ELSE 'earbuds' END
    WHEN visitor%2=0 THEN 'water-bottle' ELSE 'earbuds' END AS product) AS item
ON CONFLICT (member_id,event_id) DO UPDATE SET occurred_at=excluded.occurred_at;

INSERT INTO campaign(id,member_id,submission_id,product_id,topic_id,title,creative_type,asset_url,landing_url,
                     budget_cents,remaining_cents,starts_at,ends_at,status,rejection_reason,created_at)
SELECT ('13000000-0010-0000-0000-'||lpad(n::text,12,'0'))::uuid,owner,'demo-13-ad-'||n,product,product,
       '【演示】'||title,format,
       CASE WHEN format='IMAGE' THEN 'http://127.0.0.1:8101/media/'||product||'.webp'
            ELSE 'http://127.0.0.1:8104/media/'||clip||'.webm' END,
       'http://127.0.0.1:8101/products/'||product,10000,10000,moment-interval '7 days',moment+interval '30 days',
       status,CASE WHEN status='REJECTED' THEN '演示驳回：请补充商品说明' END,moment-interval '7 days'
FROM (VALUES
    (1,'shop','water-bottle','水壶图片广告','IMAGE',NULL,'ACTIVE'),
    (2,'shop','water-bottle','水壶视频广告','VIDEO','ad-bottle','ACTIVE'),
    (3,'shop','trekking-pole','登山杖图片广告','IMAGE',NULL,'ACTIVE'),
    (4,'shop','trekking-pole','登山杖视频广告','VIDEO','ad-pole','ACTIVE'),
    (5,'demo-13-digital','earbuds','耳机图片广告','IMAGE',NULL,'PAUSED'),
    (6,'demo-13-digital','earbuds','耳机视频广告','VIDEO','city','APPROVED'),
    (7,'demo-13-digital','earbud-case','保护套图片广告','IMAGE',NULL,'PENDING'),
    (8,'demo-13-digital','earbud-case','保护套视频广告','VIDEO','city','REJECTED')
) AS items(n,owner,product,title,format,clip,status)
CROSS JOIN demo_clock
ON CONFLICT (id) DO UPDATE SET starts_at=excluded.starts_at,ends_at=excluded.ends_at;

CREATE TEMP TABLE demo_delivery ON COMMIT DROP AS
SELECT ('13000000-'||namespace||'-0000-0000-'||lpad((campaign*10000+seq)::text,12,'0'))::uuid AS id,
       ('13000000-0010-0000-0000-'||lpad(campaign::text,12,'0'))::uuid AS campaign_id,
       slot_id,media,clicks>(seq*137)%impressions AS clicked,
       arrivals>(seq*137)%impressions AS arrived,namespace='0020' AS arrival_eligible,
       today+(moment-today)/2-((seq-1)%7)*interval '1 day' AS stamp
FROM (VALUES ('0020',1,'news-detail','news',600,48,32),
             ('0020',2,'video-feed','video',400,52,38),
             ('0030',5,'news-detail','news',50,6,0),
             ('0030',6,'video-feed','video',40,4,0))
     AS batches(namespace,campaign,slot_id,media,impressions,clicks,arrivals)
CROSS JOIN LATERAL generate_series(1,impressions) AS series(seq)
CROSS JOIN demo_clock;

INSERT INTO delivery(id,campaign_id,slot_id,member_id,created_at,impression_cents,click_cents,arrival_eligible)
SELECT id,campaign_id,slot_id,media,stamp,2,30,arrival_eligible FROM demo_delivery
ON CONFLICT (id) DO UPDATE SET created_at=excluded.created_at;

WITH inserted AS (
    INSERT INTO ad_event(delivery_id,event_type,occurred_at,charged_cents)
    SELECT id,'IMPRESSION',stamp,2 FROM demo_delivery
    UNION ALL SELECT id,'CLICK',stamp,30 FROM demo_delivery WHERE clicked
    ON CONFLICT (delivery_id,event_type) DO NOTHING RETURNING delivery_id,charged_cents
), spend AS (
    SELECT d.campaign_id,sum(e.charged_cents) AS amount
    FROM inserted e JOIN demo_delivery d ON d.id=e.delivery_id GROUP BY d.campaign_id
)
UPDATE campaign c SET remaining_cents=c.remaining_cents-spend.amount FROM spend WHERE c.id=spend.campaign_id;

UPDATE ad_event e SET occurred_at=d.stamp FROM demo_delivery d WHERE e.delivery_id=d.id;

INSERT INTO ad_click_arrival(delivery_id,token,expires_at,arrived_at)
SELECT id,gen_random_uuid(),'-infinity',CASE WHEN arrived THEN stamp END
FROM demo_delivery WHERE clicked AND arrival_eligible
ON CONFLICT (delivery_id) DO UPDATE SET arrived_at=excluded.arrived_at;
