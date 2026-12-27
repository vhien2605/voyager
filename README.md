# Voyager

Nền tảng du lịch AI-native: khám phá địa điểm, lập và quản lý chuyến đi, đặt phòng khách sạn, quản lý ngân sách, cộng tác nhóm và cộng đồng du lịch. AI là lớp hỗ trợ; sản phẩm vẫn dùng được khi không có AI, và các hành động nhạy cảm luôn cần người dùng phê duyệt.

> **Trạng thái:** giai đoạn đầu. `user-service` đã có đăng ký và đăng nhập (email, Google), hồ sơ, ảnh đại diện, sở thích và ngân sách, lịch sử hoạt động, quyền dữ liệu cho AI và quản trị tài khoản theo cấp bậc. Kiến trúc bên dưới là thiết kế đề xuất và còn thay đổi.

## Kiến trúc dự kiến

| Nhóm | Thành phần |
|---|---|
| Business services | user, place, trip, booking, finance, community, messaging, notification |
| Internal services | agent (1 Orchestrator + 3 agent chuyên trách), knowledge (ontology, Graph-first RAG), recommend (tìm kiếm, đề xuất) |
| Workers | knowledge-worker, media-worker |
| Hạ tầng | API Gateway, Eureka Server, Keycloak, RabbitMQ, PostgreSQL, MongoDB, Redis, Elasticsearch, Neo4j, RustFS, Nginx (CDN của ảnh, video riêng tư) |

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
trip-service/   Chuyến đi, lịch trình, thành viên và phiên bản (domain, application, adapter)
media-worker/   Xử lý ảnh đại diện và ảnh trong tin nhắn (domain, application, adapter)
notification-service/  Chuông thông báo (domain, application, adapter)
community-service/     Bài viết, bình luận, bảng tin trộn, tìm bài, kiểm duyệt (domain, application, adapter)
messaging-service/     Nhắn tin, dữ liệu trên MongoDB (domain, application, adapter)
recommend-service/     Tìm tin nhắn, bài viết, hashtag và chọn bài đề xuất, trên Elasticsearch (domain, application, adapter)
voyager-ui/     Frontend React + TypeScript + Vite
infra/          PostgreSQL, MongoDB, Elasticsearch, Redis, Keycloak, RabbitMQ, RustFS, CDN cho development
```

## Chạy ở máy

Cần JDK 25, Node 22, Docker.

```bash
cd infra && cp .env.example .env    # điền mười lăm mật khẩu/secret tuỳ chọn, mỗi cái ít nhất 8 ký tự, riêng MEDIA_LINK_SECRET ít nhất 32
docker compose up -d && cd ..
```

Sau đó mở mười một terminal ở thư mục gốc của repo, mỗi terminal chạy một dòng:

```bash
cd eureka-server && ./mvnw spring-boot:run
cd api-gateway && ./mvnw spring-boot:run
cd user-service && set -a && . ../infra/.env && set +a && SPRING_PROFILES_ACTIVE=development ./mvnw spring-boot:run
cd place-service && set -a && . ../infra/.env && set +a && ./mvnw spring-boot:run    # cổng 8084
cd trip-service && set -a && . ../infra/.env && set +a && ./mvnw spring-boot:run    # cổng 8087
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

Chỉ mục là bản sao, mất thì recommend-service tự đọc lại toàn bộ từ community-service. Elasticsearch chuyển sang chỉ đọc khi ổ đĩa còn dưới 1 GB, lúc đó không đăng bài được.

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

Tải lên như ảnh đại diện. Bản đã xử lý nằm ở bucket riêng tư `voyager-chat` và chỉ xem được qua CDN (Nginx, cổng 8090, cấu hình ở `infra/cdn/`) bằng link có chữ ký, sống tối đa 10 phút. messaging-service (và community-service với bài viết) ký link, CDN kiểm trước khi đọc cache hay RustFS; hai bên dùng chung `MEDIA_LINK_SECRET`.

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

### Chuyến đi

trip-service giữ chuyến đi, lịch trình, thành viên và phiên bản trong database riêng `postgres-trip` (cổng `127.0.0.1:5438`). Điểm đến và địa điểm lấy từ place-service; tên bạn bè và người được mời lấy từ user-service.

Hai biến bắt buộc trong `infra/.env`:

- `TRIP_DB_PASSWORD`: mật khẩu database của trip-service. Thiếu thì `docker compose` báo lỗi có tên biến.
- `KEYCLOAK_TRIP_CLIENT_SECRET`: secret của client `trip-service` trên Keycloak. Client này dùng client credentials để đọc danh sách bạn bè (scope `social.internal.read`). `infra/keycloak/init.sh` tạo client này mỗi lần `docker compose up`, hoặc đặt lại secret theo `infra/.env` nếu client đã có.

Biến tuỳ chọn khi chạy trip-service:

- `VOYAGER_ROUTING_OSRM_URL`: địa chỉ OSRM để tính thời gian di chuyển giữa các hoạt động. Không đặt thì trip-service ước tính theo đường chim bay (hệ số 1,4, 35 km/h), và lịch trình ghi rõ là ước tính.
- `KEYCLOAK_URL`, `VOYAGER_PLACE_SERVICE_URL`, `VOYAGER_USER_SERVICE_URL`: chỉ đổi khi không chạy theo mặc định ở máy.

Dựng OSRM cho toàn Việt Nam (một lần, hoặc khi muốn cập nhật bản đồ):

```bash
node infra/osrm/prepare.mjs     # dùng lại file OSM của job nạp địa điểm nếu có, không thì tải từ Geofabrik
docker compose -f infra/compose.yaml --profile routing up -d osrm    # cổng 127.0.0.1:5000
VOYAGER_ROUTING_OSRM_URL=http://127.0.0.1:5000    # đặt cho trip-service rồi chạy lại
```

OSRM nằm trong profile `routing` nên `docker compose up -d` thường không bật nó. Khi OSRM ngừng, trip-service tự chuyển sang ước tính.

Mỗi 30 phút trip-service làm mới tên, giờ mở cửa và ảnh của địa điểm trong lịch trình nếu bản đã lưu cũ hơn 24 giờ (tối đa 50 địa điểm mỗi lượt). Địa điểm đã bị xoá khỏi danh mục vẫn ở lại lịch trình, kèm dòng "không còn trong danh mục".

## Kiểm thử

```bash
./mvnw verify                         # trong từng service; cần Docker
cd voyager-ui && npm test             # unit test
npx playwright install chromium       # một lần
npm run e2e                           # cần hạ tầng và mười service Java ở trên đang chạy; nạp infra/.env để thử tài khoản mẫu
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
