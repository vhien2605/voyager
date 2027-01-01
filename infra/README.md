# Hạ tầng development

Docker Compose cho môi trường development của Voyager: PostgreSQL, MongoDB, Redis, Elasticsearch, RabbitMQ, Keycloak, RustFS, CDN và hộp thư thử.

## Khởi động

```bash
cp .env.example .env
docker compose up -d
```

## Biến môi trường

File `.env.example` mô tả từng biến. `.env` không được commit.

| Nhóm | Biến | Ghi chú |
|---|---|---|
| Database | `USER_DB_PASSWORD`, `PLACE_DB_PASSWORD`, `MEDIA_DB_PASSWORD`, `NOTIFICATION_DB_PASSWORD`, `COMMUNITY_DB_PASSWORD` | Bắt buộc |
| Hàng đợi, kho file | `RABBITMQ_PASSWORD`, `STORAGE_SECRET_KEY` | Bắt buộc, `STORAGE_SECRET_KEY` ít nhất 8 ký tự |
| Link ảnh, video | `MEDIA_LINK_SECRET` | Bắt buộc, ít nhất 32 ký tự ngẫu nhiên |
| Keycloak | `KEYCLOAK_ADMIN_PASSWORD`, `SEED_PASSWORD` và các biến `KEYCLOAK_*_CLIENT_SECRET` | Bắt buộc, `SEED_PASSWORD` ít nhất 8 ký tự |
| Đăng nhập Google | `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET` | Tuỳ chọn |
| Dữ liệu địa điểm | `INGEST_ADMIN_TOKEN`, `PHOTO_IMPORT_CONTACT`, `GOOGLE_PLACES_API_KEY` | Tuỳ chọn, xem [place-service](../place-service/README.md) |

## Địa chỉ

| Thành phần | Địa chỉ |
|---|---|
| Keycloak | http://localhost:8180 |
| RabbitMQ | http://localhost:15672 (user `voyager`, mật khẩu `RABBITMQ_PASSWORD`) |
| Hộp thư thử (Mailpit) | http://localhost:8025 |
| RustFS | http://localhost:9000 |
| CDN | http://localhost:8090 |
| Elasticsearch | http://localhost:9200 |
| MongoDB | `localhost:27017` |
| Redis | `localhost:6379` |
| PostgreSQL | `localhost`: user 5433, media 5434, notification 5435, community 5436, place 5437 |

## Tài khoản mẫu

Tài khoản nằm sẵn trong realm Keycloak, mật khẩu chung là `SEED_PASSWORD`. Hồ sơ mẫu của các tài khoản này được nạp khi `user-service` chạy với profile `development`.

| Email | Vai trò |
|---|---|
| `user@voyager.test` | USER |
| `moderator@voyager.test` | MODERATOR |
| `admin@voyager.test` | ADMIN |
| `superadmin@voyager.test` | SUPER_ADMIN |

Kiểm tra dữ liệu mẫu: `./check-seed.sh`.

Tài khoản ADMIN và SUPER_ADMIN có mục "Quản trị" để tìm, khoá, mở khoá tài khoản và cấp quyền theo cấp bậc. Mọi thao tác, kể cả bị từ chối, được ghi vào bảng `audit_entries`. Tài khoản chưa đăng nhập lần nào không hiện trong danh sách.

## Keycloak

Realm chỉ được import khi tạo container mới. Sau khi sửa `keycloak/voyager-realm.json`:

```bash
docker compose rm -sf keycloak && docker compose up -d
```

> Lệnh này xoá dữ liệu Keycloak đang có, gồm cả tài khoản đã đăng ký. Tài khoản mẫu được tạo lại từ file realm.

**Đăng nhập Google.** Tạo OAuth client loại Web application với redirect URI `http://localhost:8180/realms/voyager/broker/google/endpoint`, rồi đặt `GOOGLE_CLIENT_ID` và `GOOGLE_CLIENT_SECRET`. Nếu bỏ trống, trang đăng nhập không có nút Google.

**Thư đặt lại mật khẩu.** Môi trường development không gửi thư thật; thư nằm trong Mailpit.

**Gọi API hồ sơ dành cho AI.** Client `ai-test` (client credentials, secret `KEYCLOAK_AI_TEST_CLIENT_SECRET`) gọi `GET /api/ai/users/{userId}/profile` với scope `profile.ai.read`. Scope này do container `keycloak-init` tạo.

## Ảnh và video

Trình duyệt tải file thẳng lên RustFS bằng link ký sẵn, sau đó `media-worker` xử lý và báo kết quả qua RabbitMQ.

| Bucket | Nội dung | Quyền đọc |
|---|---|---|
| `voyager-uploads` | File gốc vừa tải lên, tự xoá sau một ngày | Riêng tư |
| `voyager-media` | Ảnh đại diện đã xử lý | Đọc từng file |
| `voyager-places` | Ảnh địa điểm | Đọc từng file |
| `voyager-chat` | Ảnh, video trong tin nhắn, bài viết và đánh giá | Qua CDN, link có chữ ký, sống tối đa 10 phút |

Service ký link và CDN dùng chung `MEDIA_LINK_SECRET`.

## Hàng đợi và chỉ mục tìm kiếm

- Message xử lý lỗi nằm trong các hàng đợi có đuôi `.dlq`.
- Chỉ mục trong Elasticsearch là bản sao. Khi mất, `recommend-service` tự dựng lại từ các service gốc.
- Bài viết mới và bản sửa chỉ hiện với người khác sau khi vào chỉ mục, thường trong 2 giây. Quá 20 giây thì bài mới bị huỷ, bản sửa trở về nội dung cũ. Vì vậy đăng bài cần RabbitMQ, Elasticsearch và `recommend-service` đang chạy.
- Khi ổ đĩa còn dưới 1 GB, Elasticsearch chuyển sang chỉ đọc và không đăng bài được.
- Khi `recommend-service` ngừng, tìm người chuyển sang dùng database của `user-service`; nhắn tin vẫn hoạt động, chỉ không tìm được trong nội dung tin.
