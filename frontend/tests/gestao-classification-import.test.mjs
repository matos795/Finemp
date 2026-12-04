import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import test from "node:test"

const api = readFileSync(
  new URL("../src/features/accounting-area/api/classification-import-api.ts", import.meta.url),
  "utf8",
)
const modal = readFileSync(
  new URL("../src/features/accounting-area/components/classification-import-modal.tsx", import.meta.url),
  "utf8",
)
const uploadField = readFileSync(
  new URL("../src/components/finemp/file-upload-field.tsx", import.meta.url),
  "utf8",
)
const depara = readFileSync(
  new URL("../src/features/accounting-area/pages/depara-screen.tsx", import.meta.url),
  "utf8",
)

test("Gestao classification import sends the same file through preview and confirmation", () => {
  assert.match(api, /accounting-classification-import/)
  assert.match(api, /importPath\(companyId, "preview"\)/)
  assert.match(api, /importPath\(companyId, "confirm"\)/)
  assert.match(api, /form\.append\("file", file\)/)
  assert.match(api, /expectedFileSha256/)
  assert.match(api, /expectedPreviewFingerprint/)
  assert.match(api, /allowReclassification/)
})

test("classification import exposes a review step before applying mappings", () => {
  assert.match(modal, /Pré-visualizar/)
  assert.match(modal, /WOULD_RECLASSIFY/)
  assert.match(modal, /INACTIVE_CLASSIFICATION/)
  assert.match(modal, /Classificação DRE desativada/)
  assert.match(modal, /Permitir reclassificação/)
  assert.match(modal, /\.xlsx/)
  assert.match(modal, /\.xlsm/)
  assert.match(modal, /Confirmar importação/)
})

test("De-Para wires the importer only for classification managers and Questor sources", () => {
  assert.match(depara, /canClassify/)
  assert.match(depara, /Importar classificação/)
  assert.match(depara, /ClassificationImportModal/)
  assert.match(depara, /source\.type === "QUESTOR"/)
})


test("classification import uses the reusable clickable upload field", () => {
  assert.match(modal, /FileUploadField/)
  assert.match(uploadField, /file-upload-box/)
  assert.match(uploadField, /Selecionar arquivo/)
  assert.match(uploadField, /Trocar arquivo/)
  assert.match(uploadField, /Remover arquivo/)
  assert.match(uploadField, /htmlFor=\{id\}/)
  assert.doesNotMatch(modal, /type="file"/)
})


test("classification import exposes auditable batches and safe revert", () => {
  assert.match(api, /batchId: string/)
  assert.match(api, /listClassificationImportBatches/)
  assert.match(api, /revertClassificationImportBatch/)
  assert.match(api, /accounting-classification-import\/batches/)
  assert.match(depara, /Histórico de importações/)
  assert.match(depara, /ClassificationImportHistoryModal/)
})
