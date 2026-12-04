import test from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import {
  ASSET_IMPORT_HEADERS,
  ASSET_IMPORT_TEMPLATE,
  parseAssetImportCsv,
} from "../src/features/assets/lib/asset-import.ts"

const source = (path) =>
  readFileSync(new URL(`../src/${path}`, import.meta.url), "utf8")

test("asset import template keeps the approved columns", () => {
  assert.deepEqual(ASSET_IMPORT_HEADERS, [
    "assetTag",
    "description",
    "category",
    "brandModel",
    "serialNumber",
    "acquisitionDate",
    "acquisitionValue",
    "quantity",
    "location",
    "responsible",
    "usefulLifeMonths",
    "residualPercent",
    "depreciable",
    "depreciationStartDate",
    "warrantyUntil",
    "notes",
  ])
  assert.equal(ASSET_IMPORT_TEMPLATE, ASSET_IMPORT_HEADERS.join(";") + "\r\n")
})

test("asset CSV keeps money and percentages as exact text", () => {
  const csv =
    ASSET_IMPORT_TEMPLATE +
    'PAT-1;"Notebook; diretoria";IT;Marca X;SER-1;2026-01-10;1200.00;2;Sala 1;Ana;60;10.25;sim;2026-02-01;2028-01-10;"Uso interno"\r\n'

  assert.deepEqual(parseAssetImportCsv(csv), [{
    assetTag: "PAT-1",
    description: "Notebook; diretoria",
    category: "IT",
    brandModel: "Marca X",
    serialNumber: "SER-1",
    acquisitionDate: "2026-01-10",
    acquisitionValue: "1200.00",
    quantity: 2,
    location: "Sala 1",
    responsible: "Ana",
    usefulLifeMonths: 60,
    residualPercent: "10.25",
    depreciable: true,
    depreciationStartDate: "2026-02-01",
    warrantyUntil: "2028-01-10",
    notes: "Uso interno",
  }])
})

test("asset CSV rejects malformed quotes and non integer counters", () => {
  assert.throws(
    () => parseAssetImportCsv(
      ASSET_IMPORT_TEMPLATE +
      'PAT"1";Bem;IT;;;2026-01-01;10.00;1;;;60;0;true;;;\r\n',
    ),
    /aspas no meio/,
  )

  assert.throws(
    () => parseAssetImportCsv(
      ASSET_IMPORT_TEMPLATE +
      'PAT-1;Bem;IT;;;2026-01-01;10.00;1.5;;;60;0;true;;;\r\n',
    ),
    /quantity deve ser um número inteiro/,
  )
})

test("asset import UI uses backend preview/apply and never calculates depreciation", () => {
  const dialog = source("features/assets/components/asset-import-dialog.tsx")
  const api = source("features/assets/api/assets-api.ts")
  const page = source("features/assets/pages/assets-page.tsx")

  assert.match(dialog, /previewAssetImport\(companyId, values\)/)
  assert.match(dialog, /applyAssetImport\(companyId, rows\)/)
  assert.match(dialog, /generationRef/)
  assert.match(dialog, /preview\.invalid === 0/)
  assert.match(dialog, /preview\.ready > 0/)
  assert.match(dialog, /id="assetImportFile"[\s\S]*?disabled=\{applyMutation\.isPending\}/)
  assert.match(dialog, /disabled=\{applyMutation\.isPending\}[\s\S]*?Cancelar/)
  assert.doesNotMatch(dialog, /depreciation\s*[+\-*/=]/i)

  assert.match(api, /assets[\s\S]*?\/import\/preview/)
  assert.match(api, /assets[\s\S]*?\/import\/apply/)
  assert.match(api, /JSON\.stringify\(\{ rows \}\)/)

  assert.match(page, /hasPermission\("ASSET_MANAGE"\)/)
  assert.match(page, />\s*Importar CSV\s*</)
  assert.match(page, /AssetImportDialog/)
  assert.match(page, /key=\{companyId\}/)
})

test("asset import explains create-only tag and intentionally omitted relationships", () => {
  const dialog = source("features/assets/components/asset-import-dialog.tsx")

  assert.match(dialog, /plaqueta existente nunca é sobrescrita/)
  assert.match(dialog, /Plaqueta é obrigatória somente nesta importação/)
  assert.match(dialog, /Fornecedor e centro de resultado ficam para edição\s+posterior/)
  assert.match(dialog, /não tenta relacioná-los por nome/)
  assert.match(dialog, /IT, VEHICLE, MACHINERY/)
})


test("asset parser only converts integer and boolean fields, never money", () => {
  const parser = source("features/assets/lib/asset-import.ts")
  assert.match(parser, /Number\.parseInt\(text, 10\)/)
  assert.doesNotMatch(parser, /Number\(value\(6\)\)|parseFloat\(value\(6\)\)/)
  assert.doesNotMatch(parser, /Number\(value\(11\)\)|parseFloat\(value\(11\)\)/)
})
