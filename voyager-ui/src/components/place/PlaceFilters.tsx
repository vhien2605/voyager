import type { PlaceArea, PlaceCategory, PlaceFilterOptions } from '@/types/place'

export interface FilterValue {
  categories: PlaceCategory[]
  area?: PlaceArea
  openNow: boolean
}

const BOX = 'space-y-2 rounded-3xl bg-white p-4 shadow-soft'
const LEGEND = 'font-display text-sm font-semibold text-ink-2'
const OPTION = 'flex items-center gap-2 text-sm'

/** Bộ lọc danh mục (HOẶC), khu vực và "đang mở"; giá trị luôn lấy từ URL (FR-002, FR-003). */
export function PlaceFilters({
  options,
  value,
  onChange,
}: {
  options: PlaceFilterOptions
  value: FilterValue
  onChange: (next: FilterValue) => void
}) {
  const toggle = (code: PlaceCategory) =>
    onChange({
      ...value,
      categories: value.categories.includes(code)
        ? value.categories.filter((c) => c !== code)
        : [...value.categories, code],
    })

  return (
    <div role="group" aria-label="Bộ lọc" className="space-y-3">
      <fieldset className={BOX}>
        <legend className={LEGEND}>Danh mục</legend>
        {options.categories.map(({ code, label }) => (
          <label key={code} className={OPTION}>
            <input
              type="checkbox"
              checked={value.categories.includes(code)}
              onChange={() => toggle(code)}
            />
            {label}
          </label>
        ))}
      </fieldset>
      <fieldset className={BOX}>
        <legend className={LEGEND}>Khu vực</legend>
        <label className={OPTION}>
          <input
            type="radio"
            name="area"
            checked={!value.area}
            onChange={() => onChange({ ...value, area: undefined })}
          />
          Tất cả khu vực
        </label>
        {options.areas.map(({ code, label }) => (
          <label key={code} className={OPTION}>
            <input
              type="radio"
              name="area"
              checked={value.area === code}
              onChange={() => onChange({ ...value, area: code })}
            />
            {label}
          </label>
        ))}
      </fieldset>
      <label className={`${BOX} ${OPTION}`}>
        <input
          type="checkbox"
          checked={value.openNow}
          onChange={() => onChange({ ...value, openNow: !value.openNow })}
        />
        Đang mở cửa
      </label>
    </div>
  )
}
