import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'
import { createRequire } from 'node:module'
import { test } from 'node:test'
import ts from 'typescript'

const source = await readFile(new URL('../src/utils/format.ts', import.meta.url), 'utf8')
const { outputText } = ts.transpileModule(source, {
  compilerOptions: { module: ts.ModuleKind.CommonJS, esModuleInterop: true },
})
const moduleExports = {}
new Function('require', 'exports', outputText)(createRequire(import.meta.url), moduleExports)
const { nextOccurrence, parseLocalDate, formatDate } = moduleExports

for (const [repeatType, today, expected] of [
  [1, '2026-12-08', '2027-02-28'],
  [1, '2027-02-28', '2027-02-28'],
  [1, '2027-03-01', '2028-02-29'],
  [1, '2028-02-29', '2028-02-29'],
  [1, '2028-03-01', '2029-02-28'],
  [0, '2026-12-08', '2024-02-29'],
]) {
  test(`Feb 29, repeat=${repeatType}, today=${today}: ${expected}`, () => {
    assert.equal(formatDate(nextOccurrence('2024-02-29', repeatType, parseLocalDate(today))), expected)
  })
}
