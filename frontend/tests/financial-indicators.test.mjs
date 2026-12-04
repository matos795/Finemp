import test from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"

const page = readFileSync(
  new URL("../src/features/reports/pages/financial-indicators-page.tsx", import.meta.url),
  "utf8",
)
const api = readFileSync(
  new URL("../src/features/reports/api/financial-indicators-api.ts", import.meta.url),
  "utf8",
)
const router = readFileSync(
  new URL("../src/app/router/app-router.tsx", import.meta.url),
  "utf8",
)
const navigation = readFileSync(
  new URL("../src/components/layout/navigation.ts", import.meta.url),
  "utf8",
)

test("financial indicators are published with balance and financial permission groups", () => {
  assert.match(navigation, /label:\s*"Indicadores financeiros"[\s\S]*?path:\s*"\/reports\/financial-indicators"/)
  assert.match(navigation, /\["BALANCE_SHEET_VIEW"\]/)
  assert.match(navigation, /\["FINANCIAL_ENTRY_VIEW", "FINANCIAL_ENTRY_MANAGE"\]/)
  assert.match(router, /path="\/reports\/financial-indicators"/)
  assert.match(router, /<FinancialIndicatorsPage \/>/)
})

test("financial indicators API sends only year and throughMonth", () => {
  assert.match(api, /financial-reports\/financial-indicators/)
  assert.match(api, /year:\s*String\(year\)/)
  assert.match(api, /throughMonth:\s*String\(throughMonth\)/)
})

test("financial indicators UI explains formulas without recomputing money", () => {
  assert.match(page, /Ativo circulante ÷ Passivo circulante/)
  assert.match(page, /Caixa e bancos ÷ Passivo circulante/)
  assert.match(page, /Ativo total ÷ Passivo total/)
  assert.match(page, /Ativo circulante − Estoque/)
  assert.match(page, /Passivo total ÷ Ativo total/)
  assert.match(page, /Passivo não circulante ÷ Patrimônio líquido/)
  assert.match(page, /Liquidez seca também depende da parcela do[\s\S]*estoque/)
  assert.match(page, /Ativo circulante − Passivo circulante/)
  assert.match(page, /Passivo circulante ÷ Passivo total/)
  assert.match(page, /Ativo não circulante ÷ Patrimônio líquido/)
  assert.match(page, /Resultado líquido ÷ Ativo total/)
  assert.match(page, /Resultado líquido ÷ Patrimônio líquido/)
  assert.match(page, /formatPreciseDecimal/)
  assert.match(page, /formatExactCurrency/)
  assert.doesNotMatch(page, /parseFloat|parseInt/)
  assert.doesNotMatch(page, /currentAssets\s*\/|currentLiabilities\s*\/|totalAssets\s*\/|equity\s*\//)
  assert.match(page, /cobertura parcial do Balanço e da[\s\S]*DRE operacional/)
})
