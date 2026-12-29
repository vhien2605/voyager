-- Lượt hữu ích và việc gỡ đánh giá (M20).

create table review_helpful (
  review_id uuid not null references reviews (id) on delete cascade,
  voter_id uuid not null,
  useful boolean not null,
  -- Người bấm đang bị khoá: lượt còn đó nhưng không được đếm.
  hidden boolean not null default false,
  primary key (review_id, voter_id)
);

create index review_helpful_voter on review_helpful (voter_id);

-- Chỉ thêm; không chép nội dung và không trỏ tới reviews vì đánh giá đã xoá.
create table review_removals (
  id uuid primary key,
  review_id uuid not null,
  place_id uuid not null,
  moderator_id uuid not null,
  author_id uuid not null,
  removed_at timestamptz not null
);
