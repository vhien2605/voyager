# Voyager

Nền tảng du lịch AI-native: khám phá địa điểm, lập và quản lý chuyến đi, đặt phòng khách sạn, quản lý ngân sách, cộng tác nhóm và cộng đồng du lịch. AI là lớp hỗ trợ; sản phẩm vẫn dùng được khi không có AI, và các hành động nhạy cảm luôn cần người dùng phê duyệt.

> **Trạng thái:** đang phát triển. Đã chạy được: tài khoản và hồ sơ, bạn bè, địa điểm và đánh giá, bài viết và bảng tin, nhắn tin, thông báo, tìm kiếm và đề xuất bài. Chuyến đi đang làm; đặt phòng, tài chính, AI agent và kho tri thức mới ở mức thiết kế.

## Kiến trúc

Sơ đồ là kiến trúc đích, gồm cả phần chưa có mã. Bấm vào ảnh để xem cỡ đầy đủ.

[![Kiến trúc tổng quan của Voyager](.github/images/architecture.png)](.github/images/architecture.png)

| Nhóm | Thành phần | Trạng thái |
|---|---|---|
| Business services | user, place, community, messaging, notification | Đã có |
| | trip | Đang làm |
| | booking, finance | Thiết kế |
| Internal services | recommend (chỉ mục tìm kiếm, đề xuất) | Đã có |
| | agent (1 Orchestrator + 3 agent chuyên trách), knowledge (truy xuất tri thức) | Thiết kế |
| Workers | media-worker | Đã có |
| | knowledge-worker | Thiết kế |
| Hạ tầng | API Gateway, Eureka Server, Keycloak, RabbitMQ, PostgreSQL, MongoDB, Redis, Elasticsearch, RustFS, Nginx (CDN của ảnh, video riêng tư) | Đã có |
| | MCP Server, Neo4j, pgvector | Thiết kế |

Các nguyên tắc chính:

- Mỗi service giữ database riêng; service khác chỉ đọc qua API hoặc nhận event, không truy cập database xuyên domain.
- Event đi qua transactional outbox và RabbitMQ, chỉ mang mã; bên nhận đọc lại nội dung từ service sở hữu.
- Agent gọi nghiệp vụ qua MCP tool tới API của service sở hữu. Đặt phòng và thanh toán luôn cần người dùng phê duyệt.
- recommend-service chỉ trả mã và thứ tự; service sở hữu dữ liệu kiểm quyền xem trước khi hiển thị.

### Kho tri thức (thiết kế)

Kho tri thức dùng chung cho agent và recommend-service. Nó chỉ nạp dữ liệu từ service sở hữu, không tự gọi nguồn ngoài, và không giữ tin nhắn hay sở thích cá nhân.

[![Kho tri thức: Retrieval, Storage, Ingestion](.github/images/architecture-knowledge.png)](.github/images/architecture-knowledge.png)

| Tầng | Nơi chạy | Trách nhiệm |
|---|---|---|
| Retrieval | knowledge-service | Graph-Vector Hybrid Search: đồ thị khoanh phạm vi trước, rồi tìm theo nghĩa; xếp hạng và trả kết quả kèm bằng chứng |
| Storage | Neo4j, PostgreSQL + pgvector | Lưu thực thể, quan hệ, dữ kiện, đoạn chữ và vector; hai kho nối nhau bằng mã thực thể chung |
| Ingestion | knowledge-worker | Đọc nội dung theo mã, kiểm quyền cho AI đọc, tách và nối thực thể, tạo vector, cập nhật hoặc gỡ dữ kiện |

- **Fast Path** (recommend-service): dừng ở bước Ranking, không gọi LLM.
- **Deep Path** (agent): thêm bước Reranking bằng LLM. Suy luận và viết câu trả lời (RAG) là việc của agent, không nằm trong knowledge-service.
- **Vòng tiến hóa:** phản hồi chỉ ra chỗ tri thức thiếu hoặc yếu, LLM đề xuất loại thực thể mới, đề xuất phải qua bộ câu hỏi mẫu và người duyệt rồi mới áp dụng.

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
place-service/  Danh mục địa điểm công khai: tìm kiếm, chi tiết; đánh giá địa điểm (domain, application, adapter)
media-worker/   Xử lý ảnh đại diện và ảnh trong tin nhắn (domain, application, adapter)
notification-service/  Chuông thông báo (domain, application, adapter)
community-service/     Bài viết, bình luận, bảng tin trộn, tìm bài, kiểm duyệt (domain, application, adapter)
messaging-service/     Nhắn tin, dữ liệu trên MongoDB (domain, application, adapter)
recommend-service/     Tìm người, tin nhắn, bài viết, hashtag và chọn bài đề xuất, trên Elasticsearch (domain, application, adapter)
voyager-ui/     Frontend React + TypeScript + Vite
infra/          PostgreSQL, MongoDB, Elasticsearch, Redis, Keycloak, RabbitMQ, RustFS, CDN cho development
```

## Chạy ở máy

Cần JDK 25, Node 22, Docker.

```bash
cd infra && cp .env.example .env    # điền mười tám mật khẩu/secret tuỳ chọn, mỗi cái ít nhất 8 ký tự, riêng MEDIA_LINK_SECRET ít nhất 32
docker compose up -d && cd ..
```

Sau đó mở mười terminal ở thư mục gốc của repo, mỗi terminal chạy một dòng:

```bash
cd eureka-server && ./mvnw spring-boot:run
cd api-gateway && ./mvnw spring-boot:run
cd user-service && set -a && . ../infra/.env && set +a && SPRING_PROFILES_ACTIVE=development ./mvnw spring-boot:run
cd place-service && set -a && . ../infra/.env && set +a && ./mvnw spring-boot:run    # cổng 8084
cd media-worker && set -a && . ../infra/.env && set +a && ./mvnw spring-boot:run
cd notification-service && set -a && . ../infra/.env && set +a && ./mvnw spring-boot:run
cd community-service && set -a && . ../infra/.env && set +a && ./mvnw spring-boot:run
cd messaging-service && set -a && . ../infra/.env && set +a && ./mvnw spring-boot:run    # cổng 8085
cd recommend-service && set -a && . ../infra/.env && set +a && ./mvnw spring-boot:run    # cổng 8086
cd voyager-ui && npm install && npm run dev    # http://localhost:5173
```

Keycloak chỉ import realm khi tạo container mới. Sau khi sửa realm: `cd infra && docker compose rm -sf keycloak && docker compose up -d`.

Tin nhắn nằm trong MongoDB của messaging-service. Tin nhắn thử gửi trước khi tách vẫn nằm trong các bảng cũ của community-service: không được chuyển sang và không còn hiện trong ứng dụng. recommend-service chỉ giữ bản sao để tìm và tự dựng lại được; khi nó hoặc Elasticsearch ngừng thì vẫn nhắn tin, chỉ không tìm được trong nội dung tin.

### Đăng bài và chỉ mục tìm kiếm

Bài mới, bài chia sẻ và bản sửa chữ chỉ hiện với người khác khi recommend-service đã đưa vào Elasticsearch, thường trong 2 giây. community-service điều phối việc này (saga qua RabbitMQ): quá 20 giây hoặc bị từ chối thì bài mới bị huỷ, người đăng còn nguyên nội dung để đăng lại; bản sửa thì bài giữ bản cũ. Vì vậy muốn đăng bài phải có RabbitMQ, Elasticsearch và recommend-service đang chạy; đọc, cảm xúc, bình luận thì không cần.

Chỉ mục là bản sao, mất thì recommend-service tự đọc lại toàn bộ từ community-service và user-service. Tìm người hỏi recommend-service qua client Keycloak `user-service` (secret `KEYCLOAK_USER_CLIENT_SECRET`); recommend-service ngừng thì user-service tìm bằng database, tối đa 4 lượt cùng lúc. Elasticsearch chuyển sang chỉ đọc khi ổ đĩa còn dưới 1 GB, lúc đó không đăng bài được.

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

Tải lên như ảnh đại diện. Bản đã xử lý nằm ở bucket riêng tư `voyager-chat` và chỉ xem được qua CDN (Nginx, cổng 8090, cấu hình ở `infra/cdn/`) bằng link có chữ ký, sống tối đa 10 phút. messaging-service (community-service với bài viết, place-service với đánh giá) ký link, CDN kiểm trước khi đọc cache hay RustFS; hai bên dùng chung `MEDIA_LINK_SECRET`.

### Đánh giá địa điểm

place-service giữ đánh giá, điểm và lượt hữu ích trong database của nó. Khách đọc qua `/api/places/{id}/reviews` không cần token; viết, bấm hữu ích và đọc theo tài khoản đi qua `/api/reviews`. Khoá hoặc mở khoá một tài khoản thì user-service phát `user.lock.changed`, place-service ẩn hoặc hiện lại đánh giá của người đó và tính lại điểm. place-service hỏi user-service bằng client Keycloak `place-service` (secret `KEYCLOAK_PLACE_CLIENT_SECRET`); thiếu nó thì tên người viết để trống và việc khoá tài khoản chưa tác động tới điểm.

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

### Dữ liệu địa điểm

Dữ liệu không nằm trong git. Khi place-service chạy lần đầu, Flyway nạp 38 địa điểm mẫu ở Hội An và Đà Nẵng. Muốn có thêm địa điểm thì nạp từng tỉnh từ OpenStreetMap.

1. Trong `infra/.env`, đặt `INGEST_ADMIN_TOKEN` (ít nhất 32 ký tự) và `PHOTO_IMPORT_CONTACT` (email hoặc URL liên hệ, Wikimedia yêu cầu khi tải ảnh). Chạy lại place-service.
2. Nạp một tỉnh. Mã tỉnh viết hoa, không dấu (`TUYEN_QUANG`, `DA_NANG`, `HA_NOI`…); danh sách 34 tỉnh nằm ở bảng `provinces` (migration `V4__province_destination.sql`). `GET /api/places/filters` chỉ liệt kê tỉnh đã có địa điểm.

```bash
set -a && . infra/.env && set +a
curl -i -X POST http://localhost:8084/internal/ingest-runs \
  -H "X-Internal-Token: $INGEST_ADMIN_TOKEN" -H 'Content-Type: application/json' \
  -d '{"province":"TUYEN_QUANG"}'
# header Location trả về /internal/ingest-runs/<id>: gọi GET để xem tiến độ (PENDING → RUNNING → SUCCEEDED)
curl -s http://localhost:8084/internal/ingest-runs/<id> -H "X-Internal-Token: $INGEST_ADMIN_TOKEN"
```

Mỗi tỉnh có tối đa một lượt nạp đang chạy. Lệnh gọi thẳng place-service (cổng 8084), không qua gateway.

Thời gian dự kiến:

- Lần đầu: tải file OSM Việt Nam từ Geofabrik (khoảng 340 MB) vào thư mục tạm. Các lần sau dùng lại file này nếu chưa có bản mới.
- Nạp một tỉnh: 1–3 phút. Ví dụ Đà Nẵng có khoảng 3.700 địa điểm.
- Ảnh tự tải nền sau khi nạp, chỉ cho địa điểm có liên kết Wikidata, ảnh trên OSM hoặc nằm trong danh sách ảnh tự soạn. Phần lớn quán ăn và khách sạn không có ảnh. Mỗi lượt tải 20 ảnh, mặc định 10 phút một lượt. Đặt `VOYAGER_PHOTOS_IMPORT_INTERVAL=1m` khi vừa nạp tỉnh mới (khoảng 20 ảnh/phút). Ví dụ Tuyên Quang và Đà Nẵng có khoảng 490 ảnh, tải hết trong khoảng 50 phút với `1m`. Tiến độ ảnh: `GET /internal/photo-coverage` (cùng header token).

Nạp lại một tỉnh không tạo trùng: địa điểm đã có được cập nhật, trường dự án tự soạn được giữ nguyên.

Dữ liệu © OpenStreetMap contributors, giấy phép ODbL. Ảnh lấy từ Wikimedia Commons, kèm tác giả và giấy phép của từng ảnh. Nếu chia sẻ bản sao DB cho người khác, phải giữ ghi công và giấy phép này.

## Kiểm thử

```bash
./mvnw verify                         # trong từng service; cần Docker
cd voyager-ui && npm test             # unit test
npx playwright install chromium       # một lần
npm run e2e                           # cần hạ tầng và chín service Java ở trên đang chạy; nạp infra/.env để thử tài khoản mẫu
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
