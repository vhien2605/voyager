<div align="center">

# Voyager

**Nền tảng du lịch kết hợp cộng đồng và trợ lý AI**

Khám phá địa điểm, lên kế hoạch chuyến đi và chia sẻ trải nghiệm ở cùng một nơi.

![Java](https://img.shields.io/badge/Java-25-e76f00)
![Spring Boot](https://img.shields.io/badge/Spring_Boot-4.2-6db33f)
![React](https://img.shields.io/badge/React-19-087ea4)
![TypeScript](https://img.shields.io/badge/TypeScript-7-3178c6)
![Trạng thái](https://img.shields.io/badge/trạng_thái-đang_phát_triển-f59e0b)

[Tính năng](#tính-năng) · [Kiến trúc](#kiến-trúc) · [Công nghệ](#công-nghệ) · [Cài đặt](#cài-đặt) · [Kiểm thử](#kiểm-thử) · [Tài liệu](#tài-liệu)

</div>

## Giới thiệu

Một chuyến đi thường bắt đầu từ nhiều ứng dụng rời nhau: nơi tìm địa điểm, nơi đọc đánh giá, nơi bàn với bạn bè, nơi đặt phòng. Voyager gom các bước đó vào một nền tảng, xây theo kiến trúc microservice.

Trợ lý AI là lớp hỗ trợ: mọi chức năng vẫn dùng được khi không có AI, và các hành động như đặt phòng hay thanh toán luôn cần người dùng phê duyệt.

## Tính năng

| Nhóm | Mô tả |
|---|---|
| **Địa điểm** | Tìm kiếm, lọc theo tỉnh thành và loại hình, xem chi tiết kèm ảnh |
| **Đánh giá** | Chấm sao theo từng tiêu chí, kèm nhận xét, ảnh, thẻ đặc điểm và lượt hữu ích |
| **Cộng đồng** | Đăng bài kèm ảnh và video, chia sẻ, cảm xúc, bình luận, hashtag, bảng tin có đề xuất |
| **Kết nối** | Kết bạn, theo dõi, chặn, hồ sơ công khai với mức hiển thị tuỳ chọn |
| **Nhắn tin** | Trò chuyện riêng và nhóm theo thời gian thực, gửi ảnh và video, trả lời, thu hồi, tìm trong tin nhắn |
| **Tìm kiếm** | Tìm người, bài viết và hashtag |
| **Thông báo** | Chuông thông báo và trạng thái online theo thời gian thực |
| **Tài khoản** | Đăng nhập bằng email hoặc Google, sở thích du lịch, quyền dữ liệu cho AI, quản trị theo vai trò |

### Lộ trình

- [ ] Chuyến đi: lịch trình theo ngày, thành viên, phiên bản *(đang phát triển)*
- [ ] Đặt phòng khách sạn
- [ ] Ngân sách và chia chi phí
- [ ] Trợ lý AI lập kế hoạch
- [ ] Kho tri thức du lịch: knowledge graph kết hợp tìm kiếm theo nghĩa

## Kiến trúc

![Kiến trúc hệ thống Voyager](.github/images/architecture.svg)

## Công nghệ

| Lớp | Công nghệ |
|---|---|
| Frontend | React 19, TypeScript, Vite, Tailwind CSS |
| Backend | Java 25, Spring Boot 4.2, Spring Cloud 2026.0 |
| Xác thực | Keycloak (OpenID Connect) |
| Dữ liệu | PostgreSQL, MongoDB, Redis, Elasticsearch |
| Giao tiếp | REST, WebSocket, RabbitMQ |
| Lưu trữ file | RustFS (S3), Nginx CDN, FFmpeg |
| Kiểm thử | JUnit, ArchUnit, Vitest, Playwright |

**Nguyên tắc thiết kế**

- Domain-Driven Design ba tầng trong từng service: `domain` ← `application` ← `adapter`
- Mỗi service sở hữu database riêng
- Transactional outbox và saga orchestration cho nghiệp vụ đi qua nhiều service

## Cấu trúc dự án

| Thư mục | Vai trò | Cổng |
|---|---|---|
| [`voyager-ui`](voyager-ui) | Giao diện web | 5173 |
| [`api-gateway`](api-gateway) | Điểm vào duy nhất, kiểm JWT, định tuyến | 8080 |
| [`eureka-server`](eureka-server) | Đăng ký và tìm service | 8761 |
| [`user-service`](user-service) | Tài khoản, hồ sơ, quan hệ giữa người dùng | 8081 |
| [`notification-service`](notification-service) | Thông báo, kết nối thời gian thực | 8082 |
| [`media-worker`](media-worker) | Xử lý ảnh và video | 8083 |
| [`community-service`](community-service) | Bài viết, bình luận, bảng tin, kiểm duyệt | 8084 |
| [`messaging-service`](messaging-service) | Nhắn tin | 8085 |
| [`recommend-service`](recommend-service) | Chỉ mục tìm kiếm, đề xuất | 8086 |
| [`place-service`](place-service) | Địa điểm, đánh giá | 8088 |
| [`infra`](infra) | Hạ tầng development bằng Docker Compose | |

## Cài đặt

### Yêu cầu

- JDK 25
- Node.js 22
- Docker và Docker Compose
- FFmpeg (để xử lý video)

### 1. Khởi động hạ tầng

```bash
git clone https://github.com/vhien2605/voyager.git
cd voyager/infra
cp .env.example .env        # điền mật khẩu và secret, xem infra/README.md
docker compose up -d
```

### 2. Chạy backend

Mỗi service chạy trong một terminal, từ thư mục gốc của repo. Khởi động `eureka-server` trước.

```bash
set -a && . infra/.env && set +a
cd <tên-service> && ./mvnw spring-boot:run
```

Hai service cần thêm tham số:

```bash
cd user-service && SPRING_PROFILES_ACTIVE=development ./mvnw spring-boot:run    # nạp hồ sơ mẫu
cd place-service && PORT=8088 sh mvnw spring-boot:run                           # tránh trùng cổng 8084
```

### 3. Chạy frontend

```bash
cd voyager-ui
npm install
cp .env.example .env
npm run dev
```

Mở http://localhost:5173 và đăng nhập bằng `user@voyager.test`, mật khẩu là `SEED_PASSWORD` trong `infra/.env`.

## Kiểm thử

```bash
cd <tên-service> && ./mvnw verify      # unit test, integration test, kiểm kiến trúc; cần Docker
cd voyager-ui && npm test              # unit test giao diện
```

Kiểm thử end-to-end bằng Playwright: xem [voyager-ui/README.md](voyager-ui/README.md#kiểm-thử).

## Tài liệu

- [Hạ tầng và cấu hình](infra/README.md): biến môi trường, tài khoản mẫu, Keycloak, đăng nhập Google, file và hàng đợi
- [Dữ liệu địa điểm và đánh giá](place-service/README.md): nạp địa điểm theo tỉnh, API đánh giá
- [Giao diện web](voyager-ui/README.md): cấu trúc mã, theme đăng nhập, kiểm thử

## Nguồn dữ liệu

Dữ liệu địa điểm © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright), giấy phép ODbL. Nhãn và mô tả bổ sung từ Wikidata. Ảnh từ Wikimedia Commons, kèm tác giả và giấy phép của từng ảnh.
