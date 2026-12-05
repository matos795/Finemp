import test from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"

const page = readFileSync(
  new URL("../src/features/contracts/pages/monthly-contract-billing-page.tsx", import.meta.url),
  "utf8",
)
const dialog = readFileSync(
  new URL("../src/features/contracts/components/billing-occurrence-financial-entry-dialog.tsx", import.meta.url),
  "utf8",
)
const api = readFileSync(
  new URL("../src/features/contracts/api/contracts-api.ts", import.meta.url),
  "utf8",
)
const entryDialog = readFileSync(
  new URL("../src/features/financial-entries/components/financial-entry-dialog.tsx", import.meta.url),
  "utf8",
)
const types = readFileSync(
  new URL("../src/features/contracts/types/contract.types.ts", import.meta.url),
  "utf8",
)

test("generated billing exposes financial link state and only managers can create it", () => {
  assert.match(types, /financialEntryLinked: boolean/)
  assert.match(page, /hasPermission\("CONTRACT_MANAGE"\)/)
  assert.match(page, /hasPermission\("FINANCIAL_ENTRY_MANAGE"\)/)
  assert.match(page, /line\.financialEntryLinked/)
  assert.match(page, /Lançamento criado/)
  assert.match(page, /Criar lançamento/)
  assert.match(page, /line\.status !== "GENERATED"/)
})

test("billing creation posts only financial metadata with an idempotency key", () => {
  assert.match(api, /billing-occurrences\/\$\{encodeURIComponent\(occurrenceId\)\}\/financial-entry/)
  assert.match(api, /"Idempotency-Key": crypto\.randomUUID\(\)/)
  assert.match(api, /documentDate/)
  assert.match(api, /entryDate/)
  assert.match(api, /bankAccountId/)
  assert.match(api, /categoryId/)
  assert.doesNotMatch(api, /nominalAmount:\s*values|direction:\s*values|partnerId:\s*values|dueDate:\s*values/)
})

test("billing dialog reuses the canonical financial entry form with frozen commercial facts", () => {
  assert.match(dialog, /<FinancialEntryDialog/)
  assert.match(dialog, /direction: line\.direction/)
  assert.match(dialog, /description: line\.description/)
  assert.match(dialog, /amount: amountInputFromDecimal\(line\.amount\)/)
  assert.match(dialog, /competenceEdited: true/)
  assert.match(dialog, /dueDate: line\.dueDate/)
  assert.match(dialog, /partnerId: line\.businessPartnerId/)
  for (const field of [
    "direction",
    "partnerId",
    "description",
    "amount",
    "competence",
    "dueDate",
    "costBehaviorOverride",
    "paid",
    "paymentDate",
  ]) {
    assert.match(dialog, new RegExp('"' + field + '"'), field)
  }
})

test("canonical financial form supports source-owned locked fields without locking classification inputs", () => {
  assert.match(entryDialog, /lockedFields\?: readonly \(keyof FinancialEntryForm\)\[\]/)
  assert.match(entryDialog, /locked\("partnerId"\)/)
  assert.match(entryDialog, /locked\("description"\)/)
  assert.match(entryDialog, /locked\("amount"\)/)
  assert.match(entryDialog, /locked\("dueDate"\)/)
  assert.match(entryDialog, /locked\("competence"\)/)
  assert.match(entryDialog, /locked\("costBehaviorOverride"\)/)
  assert.match(entryDialog, /locked\("paid"\)/)
  assert.doesNotMatch(entryDialog, /disabled=\{locked\("categoryId"\)\}/)
  assert.doesNotMatch(entryDialog, /disabled=\{locked\("documentDate"\)\}/)
  assert.doesNotMatch(entryDialog, /disabled=\{locked\("entryDate"\)\}/)
})

test("billing creation refreshes canonical financial data and ignores placeholder rows", () => {
  assert.match(dialog, /refreshCompanyFinancialData\(queryClient, companyId\)/)
  assert.match(page, /canCreateFinancialEntry && current && line\.occurrenceId/)
  assert.match(page, /competence: current\.competence/)
  assert.match(page, /competence=\{financialEntrySelection\.competence\}/)
})

test("billing-created financial entry is always open in the UI flow", () => {
  assert.match(dialog, /paid: false/)
  assert.match(dialog, /paymentDate: ""/)
  assert.doesNotMatch(dialog, /paymentDate:\s*values\.paymentDate/)
})
