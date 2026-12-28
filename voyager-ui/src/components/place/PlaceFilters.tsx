import type { PlaceCategory, PlaceFilterOptions } from '@/types/place'

export interface FilterValue {
  categories: PlaceCategory[]
  province?: string
  destination?: string
  openNow: boolean
}

const BOX = 'space-y-2 rounded-3xl bg-white p-4 shadow-soft'
// Legend mặc định nằm trên viền fieldset; float đưa nó vào trong khung, phần sau xuống dòng.
const LEGEND =
  'float-left mb-1 w-full font-display text-sm font-semibold text-ink-2 [&+*]:clear-both'
const OPTION = 'flex items-center gap-2 text-sm'

/**
 * Bộ lọc danh mục (HOẶC), khu vực và "đang mở"; giá trị luôn lấy từ URL. Nhóm "Khu vực" liệt kê
 * từng Province rồi các Destination của nó; chọn Destination thì bỏ Province (place-ingest FR-016).
 */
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
  const region = (province?: string, destination?: string) =>
    onChange({ ...value, province, destination })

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
            name="region"
            checked={!value.province && !value.destination}
            onChange={() => region()}
          />
          Tất cả khu vực
        </label>
        {options.provinces.map((province) => (
          <div key={province.code} className="space-y-2">
            <label className={OPTION}>
              <input
                type="radio"
                name="region"
                checked={!value.destination && value.province === province.code}
                onChange={() => region(province.code)}
              />
              {province.label}
            </label>
            {options.destinations
              .filter((d) => d.province === province.code)
              .map((destination) => (
                <label key={destination.code} className={`${OPTION} pl-6`}>
                  <input
                    type="radio"
                    name="region"
                    checked={value.destination === destination.code}
                    onChange={() => region(undefined, destination.code)}
                  />
                  {destination.label}
                </label>
              ))}
          </div>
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
