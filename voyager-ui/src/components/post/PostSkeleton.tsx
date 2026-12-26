/** Khung chờ cỡ một thẻ bài, để trang không nhảy khi bài tới. */
export function PostSkeleton({ count }: { count: number }) {
  return (
    <div role="status" aria-label="Đang tải bài viết" className="flex flex-col gap-4">
      {Array.from({ length: count }, (_, index) => (
        <div key={index} className="rounded-3xl bg-white p-5 shadow-card motion-safe:animate-pulse">
          <div className="flex items-center gap-3">
            <div className="size-10 rounded-full bg-canvas" />
            <div className="h-4 w-1/3 rounded-full bg-canvas" />
          </div>
          <div className="mt-4 h-4 rounded-full bg-canvas" />
          <div className="mt-2 h-4 w-2/3 rounded-full bg-canvas" />
          <div className="mt-4 h-24 rounded-2xl bg-canvas" />
        </div>
      ))}
    </div>
  )
}
