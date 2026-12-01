import { test } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"

const page = readFileSync(
  new URL("../src/features/platform-admin/pages/platform-admin-page.tsx", import.meta.url),
  "utf8",
)

test("platform onboarding makes the hierarchy and next step explicit", () => {
  assert.match(page, /Onboarding da empresa/)
  assert.match(page, /siga da esquerda para a direita/)
  for (const label of [
    "Escritório",
    "Cliente",
    "Empresa",
    "Acesso operacional",
  ]) {
    assert.match(page, new RegExp(label))
  }
  assert.match(page, /Disponível/)
  assert.match(page, /configure a fonte Questor\/Connector/)
})

test("platform onboarding uses FINEMP confirmation dialogs instead of browser confirms", () => {
  assert.match(page, /ConfirmDialog/)
  assert.match(page, /Excluir escritório vazio\?/)
  assert.match(page, /Excluir cliente vazio\?/)
  assert.doesNotMatch(page, /window\.confirm/)
})

test("client deletion captures the accounting-firm scope in the confirmation target", () => {
  assert.match(page, /kind: "client"; id: string; firmId: string/)
  assert.match(page, /firmId: selectedFirmId/)
  assert.match(page, /deleteClient\(target\.firmId, target\.id\)/)
})
