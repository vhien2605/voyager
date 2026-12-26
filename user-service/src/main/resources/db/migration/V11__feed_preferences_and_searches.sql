-- Mặc định là hằng số nên PostgreSQL không viết lại bảng.
alter table user_preferences
  add column personalized boolean not null default true,
  add column invite_dismissed boolean not null default false;

create table search_history (
  id          uuid         primary key,
  user_id     uuid         not null references users (user_id),
  text        varchar(100) not null,
  folded      text         not null generated always as (fold_text(text)) stored,
  searched_at timestamptz  not null,
  unique (user_id, folded)
);
