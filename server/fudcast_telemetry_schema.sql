-- FudCast isolated schema for self-hosted VPS Supabase (https://api.naborajs.me)
-- STRICT PRIVACY CONTRACT: Zero personal data — NO meals, weights, body photos,
-- names, emails, or API keys are ever stored here.
--
-- To apply (ONLY after owner approval):
--   1. Run via supabase-vps or psql on the VPS.
--   2. Add `fudcast` to PGRST_DB_SCHEMAS in /home/ubuntu/supabase-project/.env
--   3. Run: cd /home/ubuntu/supabase-project && docker compose up -d rest

CREATE SCHEMA IF NOT EXISTS fudcast;

-- 1. Anonymous install heartbeats (one row per random local UUID)
CREATE TABLE IF NOT EXISTS fudcast.installs (
    install_id    uuid PRIMARY KEY,
    platform      text NOT NULL DEFAULT 'android' CHECK (platform IN ('android', 'ios', 'web')),
    app_version   text NOT NULL CHECK (char_length(app_version) <= 40),
    country_code  text CHECK (country_code IS NULL OR char_length(country_code) = 2),
    first_seen_at timestamptz NOT NULL DEFAULT now(),
    last_seen_at  timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_fudcast_installs_last_seen
    ON fudcast.installs (last_seen_at DESC);

-- 2. Admin broadcast notices (for future FudCast Admin Panel)
CREATE TABLE IF NOT EXISTS fudcast.announcements (
    id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    title        text NOT NULL CHECK (char_length(title) <= 120),
    body         text NOT NULL CHECK (char_length(body) <= 600),
    action_label text CHECK (action_label IS NULL OR char_length(action_label) <= 40),
    action_url   text CHECK (action_url IS NULL OR action_url ~ '^https://'),
    min_version  text,
    max_version  text,
    active       boolean NOT NULL DEFAULT true,
    created_at   timestamptz NOT NULL DEFAULT now(),
    expires_at   timestamptz
);

-- 3. Optional release metadata & download counter
CREATE TABLE IF NOT EXISTS fudcast.app_releases (
    version      text PRIMARY KEY,
    apk_url      text NOT NULL CHECK (apk_url ~ '^https://'),
    notes        text,
    mandatory    boolean NOT NULL DEFAULT false,
    downloads    bigint NOT NULL DEFAULT 0,
    published_at timestamptz NOT NULL DEFAULT now()
);

-- Enable Row-Level Security on EVERY table
ALTER TABLE fudcast.installs ENABLE ROW LEVEL SECURITY;
ALTER TABLE fudcast.announcements ENABLE ROW LEVEL SECURITY;
ALTER TABLE fudcast.app_releases ENABLE ROW LEVEL SECURITY;

-- Minimal grants
GRANT USAGE ON SCHEMA fudcast TO anon, authenticated, service_role;
GRANT ALL ON ALL TABLES IN SCHEMA fudcast TO service_role;

-- Public read-only policies (no anon table writes; heartbeats go via validated RPC)
DROP POLICY IF EXISTS "public_read_active_announcements" ON fudcast.announcements;
CREATE POLICY "public_read_active_announcements"
    ON fudcast.announcements
    FOR SELECT
    TO anon, authenticated
    USING (active = true AND (expires_at IS NULL OR expires_at > now()));

DROP POLICY IF EXISTS "public_read_releases" ON fudcast.app_releases;
CREATE POLICY "public_read_releases"
    ON fudcast.app_releases
    FOR SELECT
    TO anon, authenticated
    USING (true);

GRANT SELECT ON fudcast.announcements, fudcast.app_releases TO anon, authenticated;

-- RPC 1: Upsert anonymous daily active heartbeat (no PII)
CREATE OR REPLACE FUNCTION fudcast.record_heartbeat(
    p_install_id   uuid,
    p_app_version  text,
    p_platform     text DEFAULT 'android',
    p_country_code text DEFAULT NULL
)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = fudcast, pg_temp
AS $$
DECLARE
    v_platform text := CASE WHEN p_platform IN ('android', 'ios', 'web') THEN p_platform ELSE 'android' END;
    v_version  text := left(btrim(coalesce(p_app_version, 'unknown')), 40);
    v_country  text := NULLIF(upper(left(btrim(coalesce(p_country_code, '')), 2)), '');
BEGIN
    INSERT INTO fudcast.installs (install_id, platform, app_version, country_code, first_seen_at, last_seen_at)
    VALUES (p_install_id, v_platform, v_version, v_country, now(), now())
    ON CONFLICT (install_id) DO UPDATE
    SET app_version  = EXCLUDED.app_version,
        platform     = EXCLUDED.platform,
        country_code = COALESCE(EXCLUDED.country_code, fudcast.installs.country_code),
        last_seen_at = now();
END;
$$;

-- RPC 2: Aggregate-only public stats for GitHub README / website dashboard
CREATE OR REPLACE FUNCTION fudcast.get_public_stats()
RETURNS jsonb
LANGUAGE sql
SECURITY DEFINER
STABLE
SET search_path = fudcast, pg_temp
AS $$
    SELECT jsonb_build_object(
        'total_installs', (SELECT count(*) FROM fudcast.installs),
        'dau_24h',        (SELECT count(*) FROM fudcast.installs WHERE last_seen_at >= now() - interval '24 hours'),
        'wau_7d',         (SELECT count(*) FROM fudcast.installs WHERE last_seen_at >= now() - interval '7 days'),
        'mau_30d',        (SELECT count(*) FROM fudcast.installs WHERE last_seen_at >= now() - interval '30 days'),
        'latest_version', (SELECT version FROM fudcast.app_releases ORDER BY published_at DESC LIMIT 1),
        'updated_at',     now()
    );
$$;

REVOKE ALL ON FUNCTION fudcast.record_heartbeat(uuid, text, text, text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION fudcast.record_heartbeat(uuid, text, text, text) TO anon, authenticated, service_role;

REVOKE ALL ON FUNCTION fudcast.get_public_stats() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION fudcast.get_public_stats() TO anon, authenticated, service_role;
