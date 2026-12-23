create extension if not exists unaccent;
create extension if not exists pg_trgm;

-- Bỏ dấu và chữ hoa. unaccent() chỉ là stable vì từ điển đổi được; ở đây cố định từ điển.
create function fold_text(value text) returns text
  language sql immutable strict parallel safe
  as $$ select lower(public.unaccent('public.unaccent'::regdictionary, normalize(value, NFC))) $$;

-- Để người dùng gõ % hay _ thì tìm đúng ký tự đó.
create function like_literal(value text) returns text
  language sql immutable strict parallel safe
  as $$ select replace(replace(replace(value, '\', '\\'), '%', '\%'), '_', '\_') $$;

alter table users add column name_key text generated always as (fold_text(display_name)) stored;

create index users_name_key on users using gin (name_key gin_trgm_ops);
create index usernames_active_prefix on usernames (username_key text_pattern_ops)
  where held_until is null;
