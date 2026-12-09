CREATE TABLE IF NOT EXISTS member (
  id text PRIMARY KEY, name text NOT NULL, kind text NOT NULL CHECK (kind IN ('SHOP','MEDIA')),
  enabled boolean NOT NULL DEFAULT true, token_hash text UNIQUE NOT NULL
);
CREATE TABLE IF NOT EXISTS account (
  username text PRIMARY KEY, password_hash text NOT NULL,
  role text NOT NULL CHECK (role IN ('ADMIN','ADVERTISER','PUBLISHER')), member_id text REFERENCES member(id),
  CHECK ((role='ADMIN') = (member_id IS NULL))
);
CREATE TABLE IF NOT EXISTS topic (id text PRIMARY KEY, name text NOT NULL);
INSERT INTO topic(id,name) VALUES ('backpack','登山背包'),('trekking-pole','登山杖'),('water-bottle','户外水壶'),
  ('earbuds','无线耳机'),('earbud-case','耳机保护壳'),('default','默认广告') ON CONFLICT DO NOTHING;
CREATE TABLE IF NOT EXISTS slot (
  id text PRIMARY KEY, member_id text NOT NULL REFERENCES member(id), name text NOT NULL,
  creative_type text NOT NULL CHECK (creative_type IN ('IMAGE','VIDEO')), enabled boolean NOT NULL DEFAULT true
);
CREATE TABLE IF NOT EXISTS browse_event (
  member_id text NOT NULL REFERENCES member(id), event_id text NOT NULL, browse_key text NOT NULL,
  product_id text NOT NULL, topic_id text NOT NULL REFERENCES topic(id), occurred_at timestamptz NOT NULL,
  PRIMARY KEY(member_id,event_id)
);
CREATE INDEX IF NOT EXISTS browse_topic_time ON browse_event(topic_id,occurred_at) INCLUDE (member_id,browse_key);
CREATE INDEX IF NOT EXISTS browse_user_time ON browse_event(member_id,browse_key,occurred_at) INCLUDE (topic_id);
CREATE TABLE IF NOT EXISTS campaign (
  id uuid PRIMARY KEY, member_id text NOT NULL REFERENCES member(id), submission_id text NOT NULL,
  product_id text NOT NULL, topic_id text NOT NULL REFERENCES topic(id), title text NOT NULL,
  creative_type text NOT NULL CHECK (creative_type IN ('IMAGE','VIDEO')), asset_url text NOT NULL, landing_url text NOT NULL,
  budget_cents integer NOT NULL CHECK (budget_cents > 0), remaining_cents integer NOT NULL CHECK (remaining_cents >= 0),
  starts_at timestamptz NOT NULL, ends_at timestamptz NOT NULL CHECK (ends_at > starts_at),
  status text NOT NULL CHECK (status IN ('PENDING','REJECTED','APPROVED','ACTIVE','PAUSED')), rejection_reason text,
  created_at timestamptz NOT NULL DEFAULT now(), UNIQUE (member_id,submission_id)
);
CREATE INDEX IF NOT EXISTS campaign_lookup ON campaign(creative_type,topic_id,starts_at,ends_at) WHERE status='ACTIVE';
CREATE TABLE IF NOT EXISTS delivery (
  id uuid PRIMARY KEY, campaign_id uuid NOT NULL REFERENCES campaign(id), slot_id text NOT NULL REFERENCES slot(id),
  member_id text NOT NULL REFERENCES member(id), created_at timestamptz NOT NULL DEFAULT now(),
  impression_cents integer NOT NULL, click_cents integer NOT NULL
);
CREATE TABLE IF NOT EXISTS ad_event (
  delivery_id uuid NOT NULL REFERENCES delivery(id), event_type text NOT NULL CHECK(event_type IN ('IMPRESSION','CLICK')),
  occurred_at timestamptz NOT NULL, charged_cents integer NOT NULL CHECK(charged_cents>=0),
  PRIMARY KEY (delivery_id,event_type)
);
CREATE TABLE IF NOT EXISTS visitor_link (
  id uuid PRIMARY KEY, member_id text NOT NULL REFERENCES member(id), browse_key text NOT NULL,
  media_member_id text NOT NULL REFERENCES member(id), code_hash text UNIQUE NOT NULL, alias_hash text UNIQUE,
  expires_at timestamptz NOT NULL, revoked_at timestamptz, redeemed_at timestamptz
);
CREATE TABLE IF NOT EXISTS interest_override (
  member_id text NOT NULL REFERENCES member(id), browse_key text NOT NULL,
  topic_id text REFERENCES topic(id), cleared_at timestamptz NOT NULL, PRIMARY KEY(member_id,browse_key)
);
