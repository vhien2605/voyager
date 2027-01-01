# place-service

Danh mục địa điểm và đánh giá địa điểm của Voyager.

## Chạy

Từ thư mục gốc của repo:

```bash
set -a && . infra/.env && set +a
cd place-service && PORT=8088 sh mvnw spring-boot:run
```

Cổng mặc định là 8084, trùng với `community-service`, nên cần đặt `PORT` khi chạy cả hai.

## Nạp địa điểm

Lần chạy đầu tiên, Flyway nạp sẵn 38 địa điểm mẫu ở Hội An và Đà Nẵng. Các tỉnh khác được nạp từ OpenStreetMap.

1. Đặt hai biến trong `infra/.env` rồi chạy lại service:
   - `INGEST_ADMIN_TOKEN`: ít nhất 32 ký tự, ví dụ `openssl rand -hex 32`
   - `PHOTO_IMPORT_CONTACT`: email hoặc URL liên hệ, Wikimedia yêu cầu khi tải ảnh
2. Tạo một lượt nạp:

```bash
curl -i -X POST http://localhost:8088/internal/ingest-runs \
  -H "X-Internal-Token: $INGEST_ADMIN_TOKEN" -H 'Content-Type: application/json' \
  -d '{"province":"TUYEN_QUANG"}'
```

3. Xem tiến độ bằng địa chỉ trong header `Location` (`PENDING` → `RUNNING` → `SUCCEEDED`):

```bash
curl -s http://localhost:8088/internal/ingest-runs/<id> -H "X-Internal-Token: $INGEST_ADMIN_TOKEN"
```

Mã tỉnh viết hoa, không dấu (`DA_NANG`, `HA_NOI`). Danh sách 34 tỉnh nằm trong migration `V4__province_destination.sql`. Mỗi tỉnh có tối đa một lượt nạp đang chạy; nạp lại không tạo trùng và giữ nguyên các trường do dự án tự soạn.

| Bước | Thời gian tham khảo |
|---|---|
| Tải file OSM Việt Nam (lần đầu, khoảng 340 MB) | Tuỳ đường truyền |
| Nạp một tỉnh | 1 đến 3 phút; Đà Nẵng có khoảng 3.700 địa điểm |
| Tải ảnh | Chạy nền, 20 ảnh mỗi 10 phút |

Đặt `VOYAGER_PHOTOS_IMPORT_INTERVAL=1m` để tải ảnh nhanh hơn sau khi nạp tỉnh mới. Xem tiến độ ảnh tại `GET /internal/photo-coverage` với cùng header token. Chỉ địa điểm có liên kết Wikidata, ảnh trên OSM hoặc nằm trong danh sách ảnh tự soạn mới có ảnh.

## Đánh giá

| API | Quyền |
|---|---|
| `GET /api/places/{id}/reviews` | Công khai |
| `/api/reviews/**` | Cần đăng nhập: viết, sửa, bấm hữu ích, đọc theo tài khoản |

Khi một tài khoản bị khoá hoặc mở khoá, `user-service` phát event `user.lock.changed`; `place-service` ẩn hoặc hiện lại đánh giá của tài khoản đó và tính lại điểm.

Service gọi `user-service` bằng client Keycloak `place-service`. Nếu thiếu `KEYCLOAK_PLACE_CLIENT_SECRET`, tên người viết để trống và việc khoá tài khoản không tác động tới điểm.

## Kiểm thử

```bash
sh mvnw verify      # cần Docker
```

## Giấy phép dữ liệu

Dữ liệu © OpenStreetMap contributors, giấy phép ODbL. Ảnh từ Wikimedia Commons, kèm tác giả và giấy phép của từng ảnh. Khi chia sẻ bản sao database, phải giữ các ghi công này.
