create table users (
  user_id      uuid primary key,
  email        varchar(320) not null unique,
  display_name varchar(100) not null,
  language     varchar(2)   not null,
  currency     varchar(3)   not null,
  created_at   timestamptz  not null default now()
);

create table ai_consents (
  user_id    uuid        not null references users (user_id),
  data_group varchar(20) not null,
  enabled    boolean     not null,
  primary key (user_id, data_group)
);
