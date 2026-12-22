# Voyager

Nền tảng du lịch AI-native: khám phá địa điểm, lập và quản lý chuyến đi, đặt phòng khách sạn, quản lý ngân sách, cộng tác nhóm và cộng đồng du lịch. AI là lớp hỗ trợ; sản phẩm vẫn dùng được khi không có AI, và các hành động nhạy cảm luôn cần người dùng phê duyệt.

> **Trạng thái:** giai đoạn đầu. Đã chạy được đăng ký, đăng nhập, đăng xuất và xem hồ sơ của mình. Kiến trúc bên dưới là thiết kế đề xuất và còn thay đổi.

## Kiến trúc dự kiến

| Nhóm | Thành phần |
|---|---|
| Business services | user, place, trip, booking, finance, community, notification |
| Internal services | agent (1 Orchestrator + 3 agent chuyên trách), knowledge (ontology, Graph-first RAG) |
| Workers | knowledge-worker, media-worker |
| Hạ tầng | API Gateway, Eureka Server, Keycloak, RabbitMQ, PostgreSQL, Redis, OpenSearch, Neo4j, MinIO |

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
voyager-ui/     Frontend React + TypeScript + Vite
infra/          PostgreSQL, Redis, Keycloak (realm và theme) cho development
```

## Chạy ở máy

Cần JDK 25, Node 22, Docker.

```bash
cd infra && cp .env.example .env    # điền hai mật khẩu tuỳ chọn
docker compose up -d
set -a; . ./.env; set +a; cd ..

# mỗi lệnh một terminal (user-service cần USER_DB_PASSWORD từ infra/.env)
cd eureka-server && ./mvnw spring-boot:run
cd api-gateway && ./mvnw spring-boot:run
cd user-service && ./mvnw spring-boot:run

cd voyager-ui && npm install && npm run dev    # http://localhost:5173
```

Keycloak chỉ import realm khi tạo container mới. Sau khi sửa realm: `docker compose rm -sf keycloak && docker compose up -d`.

## Kiểm thử

```bash
./mvnw verify                         # trong từng service; cần Docker
cd voyager-ui && npm test             # unit test
npx playwright install chromium       # một lần
```

### End-to-end (Playwright)

Script `voyager-ui/scripts/stack.mjs` tự bật hạ tầng Docker và ba service, chờ sẵn sàng rồi chạy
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
