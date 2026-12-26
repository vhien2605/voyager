-- place-coverage, phase Test (2026-12-26): Commons thật trả ảnh nhỏ ở thumb.wikimedia.org, host
-- chưa có trong danh sách cho phép, nên ảnh hợp lệ bị từ chối HOST. Sau khi thêm host đó, đưa các
-- ứng viên này về hàng đợi một lần để resolver xét lại.
update photo_candidates
   set status = 'PENDING', reason = null, attempts = 0, next_attempt_at = now(), updated_at = now()
 where status = 'REJECTED' and reason = 'HOST';
