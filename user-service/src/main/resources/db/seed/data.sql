-- Hồ sơ của 4 tài khoản mẫu trong infra/keycloak/voyager-realm.json (cùng ID). Chạy lại không tạo trùng.
insert into users (user_id, email, display_name, language, currency, role_level) values
  ('00000000-0000-4000-8000-000000000001', 'user@voyager.test', 'Người Dùng', 'vi', 'VND', 'USER'),
  ('00000000-0000-4000-8000-000000000002', 'moderator@voyager.test', 'Kiểm Duyệt', 'vi', 'VND', 'MODERATOR'),
  ('00000000-0000-4000-8000-000000000003', 'admin@voyager.test', 'Quản Trị', 'vi', 'VND', 'ADMIN'),
  ('00000000-0000-4000-8000-000000000004', 'superadmin@voyager.test', 'Quản Trị Tối Cao', 'vi', 'VND', 'SUPER_ADMIN')
on conflict do nothing;

insert into ai_consents (user_id, data_group, enabled)
select u.user_id, g.data_group, true
from users u
cross join (values ('PROFILE'), ('INTERESTS'), ('BUDGET'), ('ACTIVITY')) as g (data_group)
where u.email like '%@voyager.test'
on conflict do nothing;

insert into usernames (username_key, user_id, display)
select g.name, g.user_id, g.name
from (
  select u.user_id, 'user_' || substr(md5(gen_random_uuid()::text), 1, 10) as name
  from users u
  where not exists (select from usernames n where n.user_id = u.user_id)
) g
on conflict do nothing;
