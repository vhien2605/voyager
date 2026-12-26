import { Button } from '@/components/common/Button'

/** Một phần của kết quả tìm bị hỏng: chỉ phần đó báo và có nút thử lại. */
export function SearchProblem({ message, onRetry }: { message: string; onRetry: () => void }) {
  return (
    <div className="flex flex-wrap items-center justify-between gap-2 rounded-2xl bg-danger-c p-3">
      <p role="alert" className="text-sm text-danger">
        {message}
      </p>
      <Button variant="outline" onClick={onRetry}>
        Thử lại
      </Button>
    </div>
  )
}
