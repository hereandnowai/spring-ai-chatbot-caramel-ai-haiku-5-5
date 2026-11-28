create table users (id uuid primary key default gen_random_uuid(), email varchar(254) not null, password_hash text not null, created_at timestamptz not null default now());
create unique index users_email_lower_idx on users (lower(email));
