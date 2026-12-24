/** Dịch src/styles/keycloak.css thành CSS của theme Keycloak, chép kèm phông chữ.
 *  `--check` chỉ so sánh. */
import { mkdir, readdir, readFile, rm, writeFile } from 'node:fs/promises'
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
const compiled = '/* Sinh từ voyager-ui/src/styles/keycloak.css, không sửa tay. */\n' + build([])

// Phông nguồn ở src/assets/fonts; theme chỉ giữ bản sao những file CSS của nó dùng.
const assets = resolve(here, 'src/assets/fonts')
const fontsDir = resolve(dirname(target), '../fonts')
const used = [...compiled.matchAll(/\.\.\/assets\/fonts\/([\w-]+\.woff2)/g)].map(([, name]) => name)
const licences = (await readdir(assets)).filter((name) => name.startsWith('OFL-'))
const copies = [...new Set([...used, ...licences])]
const css = compiled.replaceAll('../assets/fonts/', '../fonts/')

const stray = (await readdir(fontsDir).catch(() => [])).filter((name) => !copies.includes(name))

if (process.argv.includes('--check')) {
  const same = async (path, expected) =>
    readFile(path).then(
      (actual) => actual.equals(expected),
      () => false,
    )
  let fresh = stray.length === 0 && (await same(target, Buffer.from(css)))
  for (const name of copies) {
    fresh &&= await same(resolve(fontsDir, name), await readFile(resolve(assets, name)))
  }
  if (!fresh) {
    console.error('Theme Keycloak cũ hơn nguồn: chạy `npm run theme`.')
    process.exit(1)
  }
} else {
  await writeFile(target, css)
  await mkdir(fontsDir, { recursive: true })
  for (const name of stray) await rm(resolve(fontsDir, name))
  for (const name of copies) {
    await writeFile(resolve(fontsDir, name), await readFile(resolve(assets, name)))
  }
}
