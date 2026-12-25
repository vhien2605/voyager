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

-- Database tự sinh từ body, nên thu hồi (body rỗng) thì cột này cũng rỗng.
alter table messages add column search_text text generated always as (fold_text(body)) stored;

create index messages_search on messages using gin (search_text gin_trgm_ops)
  where kind = 'TEXT' and recalled_at is null;
