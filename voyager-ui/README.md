# voyager-ui

Frontend của Voyager: React, TypeScript, Vite, React Router, Axios.

## Chạy

```bash
npm install
cp .env.example .env
npm run dev        # http://localhost:5173
```

| Lệnh | Việc |
|---|---|
| `npm run build` | Kiểm tra kiểu và build production |
| `npm run lint` | Oxlint |
| `npm run format` | Prettier |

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
