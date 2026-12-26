/** Mã SPDX sang tên đọc được: "CC-BY-SA-4.0" → "CC BY-SA 4.0", "CC0-1.0" → "CC0 1.0". */
export function licenseLabel(spdx: string) {
  const parts = spdx.split('-')
  if (parts.length < 2) return spdx
  const version = parts.pop()
  const [family, ...terms] = parts
  return [family, terms.join('-'), version].filter(Boolean).join(' ')
}
