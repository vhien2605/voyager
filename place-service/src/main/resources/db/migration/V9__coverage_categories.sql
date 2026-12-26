-- place-coverage ADR-018: ba danh mục mới, đứng sau 7 mã cũ (RULE-03: mã cũ không đổi).
alter table place_category_links drop constraint place_category_links_category_check;
alter table place_category_links add constraint place_category_links_category_check check (category in
  ('ATTRACTION', 'RESTAURANT', 'CAFE', 'BEACH', 'CULTURE', 'ENTERTAINMENT', 'HOTEL',
   'NATURE', 'MARKET', 'VILLAGE'));
