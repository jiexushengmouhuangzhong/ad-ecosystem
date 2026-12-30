ALTER TABLE delivery ADD COLUMN IF NOT EXISTS arrival_eligible boolean NOT NULL DEFAULT false;

CREATE TABLE IF NOT EXISTS ad_click_arrival (
  delivery_id uuid PRIMARY KEY REFERENCES delivery(id),
  token uuid UNIQUE NOT NULL,
  expires_at timestamptz NOT NULL,
  arrived_at timestamptz
);
