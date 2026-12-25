# Voyager

Nền tảng du lịch AI-native: khám phá địa điểm, lập và quản lý chuyến đi, đặt phòng khách sạn, quản lý ngân sách, cộng tác nhóm và cộng đồng du lịch. AI là lớp hỗ trợ; sản phẩm vẫn dùng được khi không có AI, và các hành động nhạy cảm luôn cần người dùng phê duyệt.

> **Trạng thái:** giai đoạn đầu. `user-service` đã có đăng ký và đăng nhập (email, Google), hồ sơ, ảnh đại diện, sở thích và ngân sách, lịch sử hoạt động, quyền dữ liệu cho AI và quản trị tài khoản theo cấp bậc. Kiến trúc bên dưới là thiết kế đề xuất và còn thay đổi.

## Kiến trúc dự kiến

| Nhóm | Thành phần |
|---|---|
| Business services | user, place, trip, booking, finance, community, notification |
| Internal services | agent (1 Orchestrator + 3 agent chuyên trách), knowledge (ontology, Graph-first RAG) |
| Workers | knowledge-worker, media-worker |
| Hạ tầng | API Gateway, Eureka Server, Keycloak, RabbitMQ, PostgreSQL, Redis, OpenSearch, Neo4j, RustFS, Nginx (CDN của ảnh, video riêng tư) |

Agent gọi nghiệp vụ qua MCP tool tới API của service sở hữu, không truy cập database xuyên domain.

## Công nghệ và quy ước

- Java 25, Spring Boot 4.2, Spring Cloud 2026.0
- DDD 3 layer `domain` ← `application` ← `adapter` dạng package trong mỗi service (không sub-module), ArchUnit kiểm chiều phụ thuộc
- Database theo service, transactional outbox, saga orchestration qua RabbitMQ
- TDD, coverage ≥ 90% trên code mới

## Cấu trúc repo

```
eureka-server/  Service registry
api-gateway/    Spring Cloud Gateway: JWT, CORS, thu hồi phiên
user-service/   Hồ sơ người dùng (domain, application, adapter)
place-service/  Danh mục địa điểm công khai: tìm kiếm, chi tiết (domain, application, adapter)
media-worker/   Xử lý ảnh đại diện và ảnh trong tin nhắn (domain, application, adapter)
notification-service/  Chuông thông báo (domain, application, adapter)
community-service/     Nhắn tin (domain, application, adapter)
voyager-ui/     Frontend React + TypeScript + Vite
infra/          PostgreSQL, Redis, Keycloak, RabbitMQ, RustFS, CDN cho development
```

## Chạy ở máy

Cần JDK 25, Node 22, Docker.

```bash
cd infra && cp .env.example .env    # điền mười bốn mật khẩu/secret tuỳ chọn, mỗi cái ít nhất 8 ký tự, riêng MEDIA_LINK_SECRET ít nhất 32
docker compose up -d && cd ..
```

Sau đó mở tám terminal ở thư mục gốc của repo, mỗi terminal chạy một dòng:

```bash
cd eureka-server && ./mvnw spring-boot:run
cd api-gateway && ./mvnw spring-boot:run
cd user-service && set -a && . ../infra/.env && set +a && SPRING_PROFILES_ACTIVE=development ./mvnw spring-boot:run
cd place-service && set -a && . ../infra/.env && set +a && ./mvnw spring-boot:run    # cổng 8084
cd media-worker && set -a && . ../infra/.env && set +a && ./mvnw spring-boot:run
cd notification-service && set -a && . ../infra/.env && set +a && ./mvnw spring-boot:run
cd community-service && set -a && . ../infra/.env && set +a && ./mvnw spring-boot:run
cd voyager-ui && npm install && npm run dev    # http://localhost:5173
```

Keycloak chỉ import realm khi tạo container mới. Sau khi sửa realm: `cd infra && docker compose rm -sf keycloak && docker compose up -d`.

### Đăng nhập Google và thư đặt lại mật khẩu

- **Google (tuỳ chọn):** tạo OAuth client loại Web application, redirect URI `http://localhost:8180/realms/voyager/broker/google/endpoint`, rồi đặt `GOOGLE_CLIENT_ID` và `GOOGLE_CLIENT_SECRET` trong `infra/.env`. Bỏ trống thì không có nút.
- **Thư:** development không gửi thư thật. Xem thư đặt lại mật khẩu ở http://localhost:8025.

### Giao diện đăng nhập (theme Keycloak)

Sửa `voyager-ui/src/styles/keycloak.css` (Tailwind), rồi trong `voyager-ui/` chạy `npm run theme` để sinh lại CSS của theme và commit cả hai. `npm run theme:check` báo nếu file sinh ra đã cũ. Token màu, bo góc, bóng dùng chung ở `src/styles/tokens.css`.

### Bên gọi AI (thử API hồ sơ)

Client `ai-test` (client credentials, secret `KEYCLOAK_AI_TEST_CLIENT_SECRET`) gọi `GET /api/ai/users/{userId}/profile`. Scope `profile.ai.read` do container `keycloak-init` tạo sau khi Keycloak sẵn sàng.

### Ảnh đại diện

Trình duyệt tải file thẳng lên RustFS (cổng 9000) bằng link ký sẵn; media-worker xử lý rồi user-service cập nhật hồ sơ. File trong bucket `voyager-uploads` là riêng tư và tự xoá sau một ngày; `voyager-media` chỉ cho đọc từng file. Xem hàng đợi ở http://localhost:15672 (user `voyager`, mật khẩu `RABBITMQ_PASSWORD`); message lỗi nằm trong các hàng có đuôi `.dlq`.

### Ảnh trong tin nhắn

Tải lên như ảnh đại diện. Bản đã xử lý nằm ở bucket riêng tư `voyager-chat` và chỉ xem được qua CDN (Nginx, cổng 8090, cấu hình ở `infra/cdn/`) bằng link có chữ ký, sống tối đa 10 phút. community-service ký link, CDN kiểm trước khi đọc cache hay RustFS; hai bên dùng chung `MEDIA_LINK_SECRET`.

### Quản trị

Đăng nhập bằng `admin@voyager.test` hoặc `superadmin@voyager.test` rồi mở "Quản trị": tìm tài khoản, khoá/mở khoá, cấp/thu hồi `MODERATOR` và `ADMIN` theo cấp bậc. Mọi thao tác, kể cả bị từ chối, được ghi vào bảng `audit_entries`. Tài khoản chưa từng đăng nhập vào app không hiện trong danh sách.

Service account `user-service-admin` cần `view-events`, `view-users`, `manage-users` (đã khai trong file realm; sau khi kéo code về hãy tạo lại container Keycloak).

### Tài khoản mẫu

Chỉ có ở development. Mật khẩu là `SEED_PASSWORD` trong `infra/.env`.

| Email | Role |
|---|---|
| user@voyager.test | USER |
| moderator@voyager.test | MODERATOR |
| admin@voyager.test | ADMIN |
| superadmin@voyager.test | SUPER_ADMIN |

Kiểm tra dữ liệu mẫu sau khi user-service đã chạy: `infra/check-seed.sh`.

## Kiểm thử

```bash
./mvnw verify                         # trong từng service; cần Docker
cd voyager-ui && npm test             # unit test
npx playwright install chromium       # một lần
npm run e2e                           # cần hạ tầng và sáu service Java ở trên đang chạy; nạp infra/.env để thử tài khoản mẫu
```

### End-to-end (Playwright)

Script `voyager-ui/scripts/stack.mjs` tự bật hạ tầng Docker và các service, chờ sẵn sàng rồi chạy
Playwright (Vite do Playwright tự bật). Cần Docker đang chạy và `infra/.env`. Nếu `JAVA_HOME`
của máy không phải JDK 25, thêm `JAVA_HOME_25=<thư mục JDK 25>` vào `infra/.env`.

```bash
cd voyager-ui
npm run e2e:stack                     # bật → chạy toàn bộ e2e → tắt (dùng trước khi push)
npm run e2e:stack -- -g "TC-003"      # tham số sau -- chuyển thẳng cho Playwright

npm run stack:up                      # hằng ngày: bật một lần, để chạy nền
npm run e2e -- -g "TC-001"            # chạy test bao nhiêu lần tuỳ ý
npx playwright test --ui              # giao diện Playwright để chạy và xem từng bước
npm run stack:status
npm run stack:down                    # tắt service, dừng container (giữ dữ liệu)
```

Log của từng service nằm ở `voyager-ui/.stack/logs/`.
