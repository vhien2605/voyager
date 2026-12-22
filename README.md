# Voyager

Nền tảng du lịch AI-native: khám phá địa điểm, lập và quản lý chuyến đi, đặt phòng khách sạn, quản lý ngân sách, cộng tác nhóm và cộng đồng du lịch. AI là lớp hỗ trợ; sản phẩm vẫn dùng được khi không có AI, và các hành động nhạy cảm luôn cần người dùng phê duyệt.

> **Trạng thái:** giai đoạn đầu. Mới có skeleton `api-gateway`, `user-service` và `voyager-ui`, chưa có code nghiệp vụ. Kiến trúc bên dưới là thiết kế đề xuất và còn thay đổi.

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
- DDD 3 module `domain` ← `application` ← `adapter` cho các service (chưa áp dụng cho code hiện có)
- Database theo service, transactional outbox, saga orchestration qua RabbitMQ
- TDD, coverage ≥ 90% trên code mới, ArchUnit (chưa cấu hình)

## Cấu trúc repo

```
api-gateway/    Spring Cloud Gateway (skeleton)
user-service/   User service (skeleton)
voyager-ui/     Frontend React + TypeScript + Vite
```

## Build

Cần JDK 25. Mỗi service là một project Maven độc lập:

```bash
cd api-gateway && ./mvnw clean package
```

`user-service` chưa có JDBC driver và cấu hình datasource nên chưa sẵn sàng để chạy.

Frontend: xem [voyager-ui/README.md](voyager-ui/README.md).
