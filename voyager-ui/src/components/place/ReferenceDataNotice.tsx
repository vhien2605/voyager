/** Nhắc rằng dữ liệu chỉ để tham khảo (FR-006, BR-007). */
export function ReferenceDataNotice({ updatedOn }: { updatedOn: string }) {
  return (
    <p className="rounded-2xl bg-pc px-4 py-3 text-sm text-ink-2">
      {`Cập nhật ${updatedOn}. Giờ mở cửa và giá vé có thể thay đổi.`}
    </p>
  )
}
