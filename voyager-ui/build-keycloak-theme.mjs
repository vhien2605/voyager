/** Dịch src/styles/keycloak.css thành CSS của theme Keycloak. `--check` chỉ so sánh. */
import { readFile, writeFile } from 'node:fs/promises'
import { createRequire } from 'node:module'
import { dirname, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import { compile } from 'tailwindcss'

const here = dirname(fileURLToPath(import.meta.url))
const require = createRequire(import.meta.url)
const source = resolve(here, 'src/styles/keycloak.css')
const target = resolve(here, '../infra/keycloak/themes/voyager/login/resources/css/voyager.css')

const { build } = await compile(await readFile(source, 'utf8'), {
  base: dirname(source),
  loadStylesheet: async (id, base) => {
    const path = id === 'tailwindcss' ? require.resolve('tailwindcss/index.css') : resolve(base, id)
    return { path, base: dirname(path), content: await readFile(path, 'utf8') }
  },
})
const css = '/* Sinh từ voyager-ui/src/styles/keycloak.css, không sửa tay. */\n' + build([])

if (process.argv.includes('--check')) {
  if ((await readFile(target, 'utf8')) !== css) {
    console.error('Theme Keycloak cũ hơn nguồn: chạy `npm run theme`.')
    process.exit(1)
  }
} else {
  await writeFile(target, css)
}
