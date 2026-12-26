-- place-coverage, phase Test (2026-12-26): Wikidata Enrichment trước đây chỉ nhận Place thiếu mô tả
-- hoặc tên không dấu, nên P18 và P373 của các điểm seed (Cầu Rồng…) không bao giờ được đọc. Đưa một
-- lần mọi Place có mã Q hợp lệ mà chưa có dòng vào hàng. RULE-01 vẫn giữ trường SEED.
insert into wikidata_enrichment (place_id, qid, next_attempt_at)
select r.place_id, r.external_id, now()
  from place_provider_refs r
 where r.provider = 'WIKIDATA'
   and r.external_id ~ '^Q[1-9][0-9]{0,11}$'
on conflict (place_id) do nothing;
