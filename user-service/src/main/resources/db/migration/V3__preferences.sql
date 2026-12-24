create table user_preferences (
  user_id         uuid primary key references users (user_id),
  budget_minor    bigint check (budget_minor >= 0),
  budget_currency varchar(3),
  check ((budget_minor is null) = (budget_currency is null))
);

create table user_styles (
  user_id uuid        not null references user_preferences (user_id),
  style   varchar(20) not null,
  primary key (user_id, style)
);

create table user_interests (
  user_id  uuid        not null references user_preferences (user_id),
  interest varchar(20) not null,
  primary key (user_id, interest)
);
