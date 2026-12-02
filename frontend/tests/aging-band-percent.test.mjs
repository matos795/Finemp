import { test } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"

// #676: participação de cada faixa no total em aberto, calculada no servidor.

test("the band table shows the server percentage instead of a pending dash", () => {
  const page = readFileSync(new URL("../src/features/reports/pages/open-titles-page.tsx", import.meta.url), "utf8")
  assert.match(page, /row\?\.percent \? `\$\{row\.percent\.replace\("\.", ","\)\}%` : "—"/)
  assert.match(page, /title="Participação da faixa no total em aberto"/)
  // Só o "Prazo médio a vencer" segue pendente (fórmula não confirmada).
  assert.equal([...page.matchAll(/title=\{PENDING_TITLE\}/g)].length, 1)
  assert.doesNotMatch(page, /parseFloat|Number\(row/)
})
