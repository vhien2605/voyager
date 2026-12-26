import { licenseLabel } from '@/utils/license'
import type { PlacePhoto } from '@/types/place'

/** Ghi công bắt buộc của ảnh CC (RULE-05): tác giả, giấy phép có link, link nguồn. */
export function PhotoAttribution({ photo }: { photo: PlacePhoto }) {
  return (
    <p className="mt-2 text-xs text-ink-2">
      Ảnh: {photo.author} ·{' '}
      <a href={photo.licenseUrl} target="_blank" rel="noreferrer" className="underline">
        {licenseLabel(photo.license)}
      </a>{' '}
      ·{' '}
      <a href={photo.sourceUrl} target="_blank" rel="noreferrer" className="underline">
        Nguồn
      </a>
    </p>
  )
}
