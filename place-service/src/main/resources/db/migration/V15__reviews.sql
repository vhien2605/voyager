-- Đánh giá địa điểm (M20). Điểm cộng sẵn, ghi cùng giao dịch với đánh giá (ADR-001).

create table reviews (
  id uuid primary key,
  place_id uuid not null references places (id),
  author_id uuid not null,
  criteria_set varchar(10) not null,
  comment text not null check (char_length(comment) between 10 and 2000),
  tags text[] not null,
  visited_month char(7),
  -- Trung bình sao × 20.
  level smallint not null check (level between 20 and 100),
  helpful_yes integer not null default 0 check (helpful_yes >= 0),
  helpful_no integer not null default 0 check (helpful_no >= 0),
  helpful_score integer generated always as (helpful_yes - helpful_no) stored,
  hidden boolean not null default false,
  ai_allowed boolean not null,
  ai_chosen_at timestamptz not null,
  ai_notice_version integer not null,
  version bigint not null,
  created_at timestamptz not null,
  edited_at timestamptz,
  sorted_at timestamptz generated always as (coalesce(edited_at, created_at)) stored,
  constraint reviews_one_per_author unique (place_id, author_id)
);

-- Một chỉ mục cho mỗi cách xếp ở trang địa điểm.
create index reviews_helpful on reviews (place_id, helpful_score desc, sorted_at desc, id) where not hidden;
create index reviews_newest on reviews (place_id, sorted_at desc, id) where not hidden;
create index reviews_highest on reviews (place_id, level desc, sorted_at desc, id) where not hidden;
create index reviews_lowest on reviews (place_id, level, sorted_at desc, id) where not hidden;
create index reviews_author on reviews (author_id, sorted_at desc, id);

create table review_scores (
  review_id uuid not null references reviews (id) on delete cascade,
  criterion varchar(20) not null,
  stars smallint not null check (stars between 1 and 5),
  primary key (review_id, criterion)
);

create table place_ratings (
  place_id uuid primary key references places (id),
  review_count integer not null default 0 check (review_count >= 0),
  level_sum bigint not null default 0 check (level_sum >= 0),
  -- Điểm hiện ra × 10, nửa thì lên.
  shown_tenths integer generated always as (
    case when review_count > 0 then (level_sum + review_count) / (2 * review_count) end) stored,
  -- Xếp Đánh giá cao (ADR-005): thêm sẵn 10 đánh giá mức 3,5 (70), cùng thang với level.
  rank numeric generated always as (
    case when review_count > 0 then (700 + level_sum)::numeric / (10 + review_count) end) stored
);

create table place_criterion_ratings (
  place_id uuid not null references place_ratings (place_id) on delete cascade,
  criterion varchar(20) not null,
  score_count integer not null check (score_count > 0),
  star_sum integer not null check (star_sum > 0),
  primary key (place_id, criterion)
);

create table contributors (
  -- Mã User; đặt theo vai trò như author_id.
  contributor_id uuid primary key,
  locked boolean not null default false
);

-- Lượt viết mới trong 24 giờ; không gắn với đánh giá vì xoá không trả lại lượt.
create table review_sends (
  contributor_id uuid not null references contributors (contributor_id),
  sent_at timestamptz not null
);
create index review_sends_contributor on review_sends (contributor_id, sent_at);

-- Dòng bị xoá ngay khi broker xác nhận, nên bảng chỉ giữ phần chưa phát.
create table outbox_events (
  event_id   uuid        primary key,
  type       varchar(60) not null,
  payload    text        not null,
  created_at timestamptz not null
);
create index outbox_events_created on outbox_events (created_at);
