-- TrapWatch shared reports.
-- Anyone can read reports. Anyone can add a report (with the public app key).
-- Sign-in is optional: a signed-in user can attach their user id and email.
-- Rows cannot be changed or deleted by the public app key.

create table public.reports (
  id text primary key check (char_length(id) between 1 and 80),
  type smallint not null check (type between 0 and 5),
  lat double precision not null check (lat between -90 and 90),
  lon double precision not null check (lon between -180 and 180),
  ts bigint not null check (ts > 0),
  note text not null default '' check (char_length(note) <= 300),
  user_id uuid references auth.users (id) on delete set null,
  author text not null default '' check (char_length(author) <= 120),
  created_at timestamptz not null default now()
);

create index reports_ts_idx on public.reports (ts desc);
-- ALPR / Flock camera reports stay live for a year, so keep them easy to find.
create index reports_alpr_ts_idx on public.reports (ts desc) where type = 2;
create index reports_user_id_idx on public.reports (user_id) where user_id is not null;

alter table public.reports enable row level security;

-- The phone app uses the public (publishable / anon) key.
revoke all on table public.reports from anon, authenticated;
grant select, insert on table public.reports to anon, authenticated;
grant select, insert, update, delete on table public.reports to service_role;

drop policy if exists "anyone can read reports" on public.reports;
create policy "anyone can read reports"
  on public.reports for select
  to anon, authenticated
  using (true);

drop policy if exists "anyone can add reports" on public.reports;
create policy "anyone can add reports"
  on public.reports for insert
  to anon, authenticated
  with check (
    -- Anonymous report: no user id and no author name.
    (user_id is null and author = '')
    -- Signed-in report: the user id must be the caller.
    or (user_id = (select auth.uid()))
  );
