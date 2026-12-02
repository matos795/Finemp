import { test } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import { alertBadge, overdueAlerts } from "../src/components/layout/header-alerts-model.ts"

// #672: alertas de títulos vencidos e atalho de tutoriais na barra de ações.

function read(path) {
  return readFileSync(new URL(`../src/${path}`, import.meta.url), "utf8")
}

test("one alert per direction with overdue titles, with the server amount as is", () => {
  const alerts = overdueAlerts(
    { direction: "EXPENSE", overdueCount: 2, overdueAmount: "150.30" },
    { direction: "INCOME", overdueCount: 1, overdueAmount: "99.90" },
  )
  assert.deepEqual(alerts.map((alert) => [alert.id, alert.count, alert.amount, alert.path]), [
    ["payables", 2, "150.30", "/reports/payables"],
    ["receivables", 1, "99.90", "/reports/receivables"],
  ])
  assert.equal(alerts[0].label, "contas a pagar vencidas")
  assert.equal(alerts[1].label, "conta a receber vencida")
})

test("no overdue titles, or no data, means no alert and no badge", () => {
  assert.deepEqual(overdueAlerts({ direction: "EXPENSE", overdueCount: 0, overdueAmount: "0.00" }, undefined), [])
  assert.deepEqual(overdueAlerts(null, null), [])
  assert.equal(alertBadge([]), null)
})

test("the badge counts titles and caps at 99+", () => {
  const alerts = overdueAlerts(
    { direction: "EXPENSE", overdueCount: 60, overdueAmount: "1.00" },
    { direction: "INCOME", overdueCount: 45, overdueAmount: "1.00" },
  )
  assert.equal(alertBadge(alerts), "99+")
  assert.equal(alertBadge(alerts.slice(1)), "45")
})

test("the action bar has no disabled 'em breve' buttons anymore", () => {
  const bar = read("components/layout/page-actions.tsx")
  assert.doesNotMatch(bar, /em breve/i)
  assert.doesNotMatch(bar, /\bdisabled\b/)
  assert.match(bar, /navigate\("\/help\/tutorials"\)/)
  assert.match(bar, /<HeaderAlerts \/>/)
  const alerts = read("components/layout/header-alerts.tsx")
  assert.match(alerts, /getOpenTitlesAging\(companyId!, direction, asOf, "ALL"\)/)
  assert.match(alerts, /enabled: Boolean\(companyId\) && allowed/)
  // O contador só usa dados com permissão e com as duas direções carregadas.
  assert.match(alerts, /const ready = Boolean\(companyId\) && allowed && payables\.isSuccess && receivables\.isSuccess/)
  assert.match(alerts, /const alerts = ready \? overdueAlerts\(payables\.data, receivables\.data\) : \[\]/)
  for (const match of alerts.matchAll(/<button\b[\s\S]*?>/g)) {
    assert.match(match[0], /onClick=|type="submit"|disabled(?!=\{false\})/, match[0])
  }
})
