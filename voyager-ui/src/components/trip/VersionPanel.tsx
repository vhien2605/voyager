import { useCallback, useEffect, useState } from 'react'
import { Button } from '@/components/common/Button'
import { ConfirmDialog } from '@/components/common/ConfirmDialog'
import { Dialog } from '@/components/common/Dialog'
import { ItineraryTimeline } from '@/components/trip/ItineraryTimeline'
import { tripService } from '@/services/tripService'
import type { ApiError } from '@/types/api'
import type { ItineraryView, VersionSummary } from '@/types/trip'
import { activityCountLabel, formatVersionTime } from '@/utils/itineraryFormat'

const NOTE_MAX = 200
const UNSUPPORTED = 'Phiên bản này được lưu theo định dạng cũ, không xem hay khôi phục được nữa.'

const isStale = (error: unknown) => (error as ApiError).status === 412
const isUnsupported = (error: unknown) => (error as ApiError).code === 'VERSION_UNSUPPORTED'

const noop = () => {}

/**
 * Itinerary Version (FR-014): lưu bản hiện tại kèm ghi chú, xem trước một bản (chỉ đọc) và khôi
 * phục. Khôi phục tự lưu bản hiện tại trước (RULE-13). VIEWER chỉ xem.
 */
export function VersionPanel({
  tripId,
  revision,
  canEdit,
  onSaved,
  onRestored,
  onStale,
}: {
  tripId: string
  revision: number
  canEdit: boolean
  /** Lưu xong: Revision mới của Trip. */
  onSaved: (revision: number) => void
  onRestored: (view: ItineraryView) => void
  /** 412: trang tải lại Trip và lịch trình. */
  onStale: () => void
}) {
  const [versions, setVersions] = useState<VersionSummary[]>()
  const [failed, setFailed] = useState(false)
  const [note, setNote] = useState('')
  const [saving, setSaving] = useState(false)
  const [problem, setProblem] = useState<string>()
  const [preview, setPreview] = useState<{ number: number; view: ItineraryView }>()
  const [restoring, setRestoring] = useState<VersionSummary>()

  const load = useCallback(() => {
    tripService.listVersions(tripId).then(
      (list) => {
        setVersions(list)
        setFailed(false)
      },
      () => setFailed(true),
    )
  }, [tripId])

  useEffect(load, [load])

  async function save() {
    setSaving(true)
    setProblem(undefined)
    try {
      const saved = await tripService.saveVersion(tripId, revision, note.trim() || undefined)
      setNote('')
      onSaved(saved.revision)
      load()
    } catch (error) {
      if (isStale(error)) onStale()
      else setProblem('Chưa lưu được phiên bản. Thử lại sau.')
    } finally {
      setSaving(false)
    }
  }

  async function open(number: number) {
    setProblem(undefined)
    try {
      setPreview({ number, view: await tripService.previewVersion(tripId, number) })
    } catch (error) {
      setProblem(isUnsupported(error) ? UNSUPPORTED : 'Không mở được phiên bản. Thử lại sau.')
    }
  }

  /** Lỗi định dạng và 412 đóng hộp hỏi lại rồi báo ở bảng; lỗi khác hiện trong hộp. */
  async function restore(version: VersionSummary) {
    try {
      onRestored(await tripService.restoreVersion(tripId, revision, version.number))
      load()
    } catch (error) {
      if (isStale(error)) onStale()
      else if (isUnsupported(error)) setProblem(UNSUPPORTED)
      else throw error
    }
  }

  return (
    <section aria-label="Phiên bản lịch trình" className="space-y-3">
      <h3 className="font-display text-base font-bold text-ink">Phiên bản lịch trình</h3>
      {canEdit && (
        <form
          className="flex flex-wrap items-end gap-2"
          onSubmit={(event) => {
            event.preventDefault()
            void save()
          }}
        >
          <label className="min-w-48 flex-1 text-sm text-ink-2">
            Ghi chú phiên bản
            <input
              value={note}
              maxLength={NOTE_MAX}
              placeholder="Ví dụ: trước khi đổi ngày 2"
              className="mt-1 h-9 w-full rounded-xl border border-line px-3 text-sm text-ink"
              onChange={(event) => setNote(event.target.value)}
            />
          </label>
          <Button type="submit" variant="outline" className="h-9 px-4" disabled={saving}>
            Lưu phiên bản
          </Button>
        </form>
      )}
      {problem && (
        <p role="alert" className="rounded-2xl bg-danger-c px-4 py-2.5 text-sm text-danger">
          {problem}
        </p>
      )}
      {failed ? (
        <p role="alert" className="text-sm text-danger">
          Không tải được danh sách phiên bản. Thử tải lại trang.
        </p>
      ) : !versions ? (
        <p className="text-sm text-ink-2">Đang tải phiên bản…</p>
      ) : versions.length === 0 ? (
        <p className="text-sm text-ink-2">Chưa có phiên bản nào.</p>
      ) : (
        <ol className="space-y-2">
          {versions.map((v) => (
            <li
              key={v.number}
              className="flex flex-wrap items-center justify-between gap-2 rounded-2xl border border-line p-3"
            >
              <div className="min-w-0 space-y-0.5 text-sm">
                <p className="font-semibold text-ink">
                  Phiên bản {v.number}
                  {v.latest && (
                    <span className="ml-2 rounded-full bg-pc px-2 py-0.5 text-xs text-primary">
                      Mới nhất
                    </span>
                  )}
                  {v.kind === 'BEFORE_RESTORE' && (
                    <span className="ml-2 text-xs font-normal text-ink-2">
                      Tự lưu trước khi khôi phục
                    </span>
                  )}
                </p>
                {v.note && <p className="text-ink">{v.note}</p>}
                <p className="text-xs text-ink-2">
                  {activityCountLabel(v.activityCount)} · {formatVersionTime(v.createdAt)} ·{' '}
                  {v.createdBy.displayName ?? v.createdBy.username ?? 'Một thành viên'}
                </p>
              </div>
              <div className="flex gap-1.5">
                <Button
                  variant="ghost"
                  className="h-8 px-3 text-sm"
                  aria-label={`Xem phiên bản ${v.number}`}
                  onClick={() => void open(v.number)}
                >
                  Xem
                </Button>
                {canEdit && (
                  <Button
                    variant="outline"
                    className="h-8 px-3 text-sm"
                    aria-label={`Khôi phục phiên bản ${v.number}`}
                    onClick={() => {
                      setProblem(undefined)
                      setRestoring(v)
                    }}
                  >
                    Khôi phục
                  </Button>
                )}
              </div>
            </li>
          ))}
        </ol>
      )}
      {preview && (
        <Dialog
          title={`Phiên bản ${preview.number}`}
          className="max-w-3xl"
          onClose={() => setPreview(undefined)}
        >
          <div className="mt-3 max-h-[70vh] overflow-y-auto">
            <ItineraryTimeline
              view={preview.view}
              canEdit={false}
              onAdd={noop}
              onEdit={noop}
              onRemove={noop}
              onMove={noop}
            />
          </div>
          <div className="mt-4 flex justify-end">
            <Button variant="outline" onClick={() => setPreview(undefined)}>
              Đóng
            </Button>
          </div>
        </Dialog>
      )}
      {restoring && (
        <ConfirmDialog
          title={`Khôi phục phiên bản ${restoring.number}?`}
          action="Khôi phục"
          failed="Chưa khôi phục được. Vui lòng thử lại."
          run={() => restore(restoring)}
          onClose={() => setRestoring(undefined)}
          onDone={() => setRestoring(undefined)}
        >
          Lịch trình và điểm đến hiện tại sẽ được tự lưu thành một phiên bản, rồi thay bằng nội dung
          của phiên bản {restoring.number}.
        </ConfirmDialog>
      )}
    </section>
  )
}
