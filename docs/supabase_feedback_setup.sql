-- ============================================================================
-- Lynx Feedback & Bug Reports — Supabase PostgreSQL Schema
-- Execute this file in: Supabase Dashboard -> SQL Editor -> New Query -> Run
--
-- Security Model (Rules 9, 10, 11, 12):
-- - Frontend APK uses ONLY optional anon key (never service_role or secrets).
-- - Row Level Security (RLS) is ENABLED with explicit deny policies for anon
--   and authenticated roles; ALL writes go through the server-side Edge
--   Function `lynx-feedback` (which uses SUPABASE_SERVICE_ROLE_KEY internally).
-- - Diagnostic ZIP files and full JSON reports are archived in your private
--   Google Drive folder via OAuth2 refresh token stored ONLY in Edge Secrets.
-- ============================================================================

CREATE EXTENSION IF NOT EXISTS pgcrypto;

CREATE TABLE IF NOT EXISTS public.lynx_feedback_reports (
    id                  uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    report_code         text NOT NULL UNIQUE,
    kind                text NOT NULL CHECK (kind IN ('bug', 'suggestion')),
    category            text CHECK (category IS NULL OR category IN ('battery', 'performance', 'hud', 'thermal', 'feature', 'ui', 'other')),
    status              text NOT NULL DEFAULT 'new'
                        CHECK (status IN ('new', 'triaged', 'resolved', 'closed')),
    title               text NOT NULL CHECK (char_length(title) BETWEEN 3 AND 160),
    description         text NOT NULL CHECK (char_length(description) BETWEEN 1 AND 5000),
    contact             text CHECK (contact IS NULL OR char_length(contact) <= 160),
    app_version         text CHECK (app_version IS NULL OR char_length(app_version) <= 64),
    module_version      text CHECK (module_version IS NULL OR char_length(module_version) <= 64),
    soc_label           text CHECK (soc_label IS NULL OR char_length(soc_label) <= 120),
    android_release     text CHECK (android_release IS NULL OR char_length(android_release) <= 64),
    device_info         jsonb NOT NULL DEFAULT '{}'::jsonb,
    has_diagnostic_zip  boolean NOT NULL DEFAULT false,
    zip_filename        text CHECK (zip_filename IS NULL OR char_length(zip_filename) <= 180),
    zip_size_bytes      integer CHECK (zip_size_bytes IS NULL OR (zip_size_bytes >= 0 AND zip_size_bytes <= 15728640)),
    drive_report_id     text,
    drive_report_url    text,
    drive_zip_id        text,
    drive_zip_url       text,
    telegram_sent       boolean NOT NULL DEFAULT false,
    client_ip_hash      text,
    created_at          timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_lynx_feedback_created_at
    ON public.lynx_feedback_reports (created_at DESC);

CREATE INDEX IF NOT EXISTS idx_lynx_feedback_kind_status
    ON public.lynx_feedback_reports (kind, status);

COMMENT ON TABLE public.lynx_feedback_reports IS
    'Metadata store for Lynx bug reports and feature suggestions submitted via the lynx-feedback Edge Function.';

-- Mandatory Row Level Security (RLS)
ALTER TABLE public.lynx_feedback_reports ENABLE ROW LEVEL SECURITY;

-- Force RLS even for table owners where applicable (service_role bypasses RLS in Supabase)
ALTER TABLE public.lynx_feedback_reports FORCE ROW LEVEL SECURITY;

-- Clean slate on re-run
DROP POLICY IF EXISTS "deny_anon_select_feedback" ON public.lynx_feedback_reports;
DROP POLICY IF EXISTS "deny_anon_insert_feedback" ON public.lynx_feedback_reports;
DROP POLICY IF EXISTS "deny_anon_update_feedback" ON public.lynx_feedback_reports;
DROP POLICY IF EXISTS "deny_anon_delete_feedback" ON public.lynx_feedback_reports;

-- Restrict direct client access (Edge Function writes via service_role key)
CREATE POLICY "deny_anon_select_feedback"
    ON public.lynx_feedback_reports
    FOR SELECT
    TO anon, authenticated
    USING (false);

CREATE POLICY "deny_anon_insert_feedback"
    ON public.lynx_feedback_reports
    FOR INSERT
    TO anon, authenticated
    WITH CHECK (false);

CREATE POLICY "deny_anon_update_feedback"
    ON public.lynx_feedback_reports
    FOR UPDATE
    TO anon, authenticated
    USING (false)
    WITH CHECK (false);

CREATE POLICY "deny_anon_delete_feedback"
    ON public.lynx_feedback_reports
    FOR DELETE
    TO anon, authenticated
    USING (false);

-- Revoke direct grants from public API roles (defense-in-depth)
REVOKE ALL ON TABLE public.lynx_feedback_reports FROM anon, authenticated;

-- ============================================================================
-- Safe migration if the table already existed before `category` was added:
--   ALTER TABLE public.lynx_feedback_reports
--     ADD COLUMN IF NOT EXISTS category text
--     CHECK (category IS NULL OR category IN ('battery', 'performance', 'hud', 'thermal', 'feature', 'ui', 'other'));
--
-- Verification Query (run after applying above):
--   SELECT tablename, rowsecurity FROM pg_tables
--   WHERE schemaname = 'public' AND tablename = 'lynx_feedback_reports';
--   SELECT policyname, cmd, roles FROM pg_policies
--   WHERE schemaname = 'public' AND tablename = 'lynx_feedback_reports';
-- ============================================================================
