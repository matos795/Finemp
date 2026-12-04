import test from "node:test"
import assert from "node:assert/strict"
import { tutorialCatalog } from "../src/features/help/tutorials/tutorial-registry.ts"

test("help catalog explains only migration flows already available", () => {
  const tutorial = tutorialCatalog.find(
    (item) => item.title === "Migrar cadastros iniciais",
  )

  assert.ok(tutorial)
  assert.equal(tutorial.guides.length, 0)

  const text = tutorial.steps.join("\n")
  assert.match(text, /Clientes e fornecedores/)
  assert.match(text, /template FINEMP/)
  assert.match(text, /Documentos já cadastrados são preservados/)
  assert.match(text, /Centros de resultado/)
  assert.match(text, /centro pai antes de seus subcentros/)
  assert.match(text, /Estoque › Produtos e saldos/)
  assert.match(text, /importe os produtos por SKU/)
  assert.match(text, /SKU já cadastrado é preservado/)
  assert.match(text, /Contas bancárias e caixa manualmente/)
  assert.match(text, /saldo inicial e data de abertura são fatos financeiros/)
  assert.match(text, /plano padrão FINEMP/)
  assert.doesNotMatch(text, /importar contas bancárias/i)
})
