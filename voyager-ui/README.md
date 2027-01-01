# voyager-ui

Frontend của Voyager: React, TypeScript, Vite, React Router, Axios.

## Chạy

```bash
npm install
cp .env.example .env
npm run dev        # http://localhost:5173
```

| Lệnh             | Việc                              |
| ---------------- | --------------------------------- |
| `npm run build`  | Kiểm tra kiểu và build production |
| `npm run lint`   | Oxlint                            |
| `npm run format` | Prettier                          |

## Cấu trúc `src/`

```
app/          App gốc và provider toàn cục
assets/       Ảnh, font
components/   common/ (tái sử dụng), layout/ (khung trang)
config/       Đọc biến môi trường
constants/    Hằng số, đường dẫn
contexts/     React context
hooks/        Custom hook dùng chung
pages/        Mỗi trang một thư mục
routes/       Cấu hình router
services/     HTTP client và API theo domain
styles/       CSS toàn cục
types/        Kiểu dùng chung
utils/        Hàm tiện ích thuần
```

Quy ước: import bằng alias `@/`; component không gọi Axios trực tiếp mà đi qua `services/`.

## Kiểm thử

```bash
npm test                              # unit test kèm độ phủ
npx playwright install chromium       # cài trình duyệt, một lần
npm run e2e                           # end-to-end, cần hạ tầng và backend đang chạy
npm run e2e -- -g "TC-001"            # chạy một ca
npx playwright test --ui              # xem từng bước trên giao diện Playwright
```

Script `scripts/stack.mjs` bật sẵn hạ tầng và backend cho Playwright:

| Lệnh                   | Việc                                  |
| ---------------------- | ------------------------------------- |
| `npm run e2e:stack`    | Bật, chạy toàn bộ e2e, rồi tắt        |
| `npm run stack:up`     | Bật và để chạy nền                    |
| `npm run stack:status` | Xem thành phần đang chạy              |
| `npm run stack:down`   | Tắt service và container, giữ dữ liệu |

Script chưa bật `community-service`, `messaging-service` và `recommend-service`; các ca về bài viết, tin nhắn và tìm kiếm cần chạy thêm ba service này. Log nằm ở `.stack/logs/`. Nếu `JAVA_HOME` không phải JDK 25, đặt `JAVA_HOME_25` trong `infra/.env`.

## Theme đăng nhập

Trang đăng nhập Keycloak dùng chung token màu, bo góc và bóng ở `src/styles/tokens.css`. Sau khi sửa `src/styles/keycloak.css`:

```bash
npm run theme          # sinh lại CSS của theme, commit cả hai file
npm run theme:check    # kiểm tra file sinh ra có bị cũ
```
