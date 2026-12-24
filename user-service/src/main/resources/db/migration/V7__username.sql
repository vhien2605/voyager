alter table users
  add column visibility          varchar(10) not null default 'MEMBERS',
  add column username_changed_at timestamptz;

-- Tên đang dùng (held_until trống) và tên cũ còn được giữ nằm chung một khoá chính,
-- nên hai người không thể giành cùng một tên.
create table usernames (
  username_key varchar(30) primary key check (username_key = lower(username_key)),
  user_id      uuid        not null references users (user_id),
  display      varchar(30) not null,
  held_until   timestamptz
);

create unique index usernames_one_active on usernames (user_id) where held_until is null;

-- Tài khoản đã có: tên ngẫu nhiên, không suy ra từ email. Trùng thì vòng sau sinh lại.
do $$
begin
  while exists (select from users u where not exists (select from usernames n where n.user_id = u.user_id)) loop
    insert into usernames (username_key, user_id, display)
    select g.name, g.user_id, g.name
    from (
      select u.user_id, 'user_' || substr(md5(gen_random_uuid()::text), 1, 10) as name
      from users u
      where not exists (select from usernames n where n.user_id = u.user_id)
    ) g
    on conflict do nothing;
  end loop;
end $$;
