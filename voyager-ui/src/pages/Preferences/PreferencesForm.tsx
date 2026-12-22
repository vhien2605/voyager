import { useState, type FormEvent } from 'react'
import { Button } from '@/components/common/Button'
import { Field, inputClass } from '@/components/common/Field'
import { userService } from '@/services/userService'
import type { Preferences } from '@/types/api'

const STYLES = {
  RELAXATION: 'Nghỉ dưỡng',
  ADVENTURE: 'Khám phá mạo hiểm',
  CULTURE: 'Văn hoá',
  FOOD: 'Ẩm thực',
  NATURE: 'Thiên nhiên',
}
const INTERESTS = {
  BEACH: 'Biển',
  MOUNTAIN: 'Núi',
  HISTORY: 'Lịch sử',
  FOOD: 'Ẩm thực',
  CAFE: 'Cà phê',
  NIGHTLIFE: 'Cuộc sống về đêm',
  SHOPPING: 'Mua sắm',
  PHOTOGRAPHY: 'Chụp ảnh',
}

/** 10 mũ số chữ số lẻ của loại tiền: VND là 1, USD là 100. */
function minorPerUnit(currency: string) {
  const format = new Intl.NumberFormat('en', { style: 'currency', currency })
  return 10 ** (format.resolvedOptions().maximumFractionDigits ?? 2)
}

function Choices({
  legend,
  name,
  options,
  chosen,
  onChange,
}: {
  legend: string
  name: string
  options: Record<string, string>
  chosen: string[]
  onChange: (next: string[]) => void
}) {
  return (
    <fieldset>
      <legend className="text-xs font-semibold text-ink-2">{legend}</legend>
      <div className="mt-2 flex flex-wrap gap-2">
        {Object.entries(options).map(([code, label]) => (
          <label
            key={code}
            className="flex cursor-pointer items-center gap-2 rounded-full border border-line px-3 py-1.5 text-sm has-checked:border-primary has-checked:bg-pc"
          >
            <input
              type="checkbox"
              name={name}
              checked={chosen.includes(code)}
              onChange={(event) =>
                onChange(
                  event.target.checked ? [...chosen, code] : chosen.filter((it) => it !== code),
                )
              }
            />
            {label}
          </label>
        ))}
      </div>
    </fieldset>
  )
}

export function PreferencesForm({
  initial,
  defaultCurrency,
}: {
  initial: Preferences
  defaultCurrency: string
}) {
  const currency = initial.budgetCurrency ?? defaultCurrency
  const [styles, setStyles] = useState(initial.styles)
  const [interests, setInterests] = useState(initial.interests)
  const [budget, setBudget] = useState(
    initial.budgetMinor === null ? '' : String(initial.budgetMinor / minorPerUnit(currency)),
  )
  const [message, setMessage] = useState<{ ok: boolean; text: string }>()

  const save = async (event: FormEvent) => {
    event.preventDefault()
    setMessage(undefined)
    const budgetMinor = budget === '' ? null : Math.round(Number(budget) * minorPerUnit(currency))
    try {
      await userService.putPreferences({
        styles,
        interests,
        budgetMinor,
        budgetCurrency: budgetMinor === null ? null : currency,
      })
      setMessage({ ok: true, text: 'Đã lưu sở thích.' })
    } catch {
      setMessage({ ok: false, text: 'Chưa lưu được. Vui lòng thử lại.' })
    }
  }

  return (
    <form onSubmit={save} className="mt-4 space-y-4">
      <Choices
        legend="Phong cách du lịch"
        name="styles"
        options={STYLES}
        chosen={styles}
        onChange={setStyles}
      />
      <Choices
        legend="Mối quan tâm"
        name="interests"
        options={INTERESTS}
        chosen={interests}
        onChange={setInterests}
      />
      <div className="flex items-end gap-2">
        <Field label="Ngân sách mỗi chuyến">
          <input
            type="number"
            min="0"
            step="any"
            className={inputClass}
            value={budget}
            onChange={(event) => setBudget(event.target.value)}
          />
        </Field>
        <span className="pb-2 text-sm text-ink-2">{currency}</span>
      </div>
      {message && (
        <p
          role={message.ok ? 'status' : 'alert'}
          className={message.ok ? 'text-sm text-primary' : 'text-sm text-danger'}
        >
          {message.text}
        </p>
      )}
      <Button type="submit">Lưu sở thích</Button>
    </form>
  )
}
