import { test } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"

test("Connector onboarding distinguishes new and rotated one-time secrets", () => {
  const section = readFileSync(
    new URL("../src/features/platform-admin/components/connector-administration-section.tsx", import.meta.url),
    "utf8",
  )

  assert.match(section, /useState<"ISSUED" \| "ROTATED" \| null>\(null\)/)
  assert.match(section, /setOneTimeSecretPurpose\("ISSUED"\)/)
  assert.match(section, /setOneTimeSecretPurpose\("ROTATED"\)/)
  assert.match(section, /use Atualizar credencial no Connector Manager/)
  assert.match(section, /use Adicionar empresa no Connector Manager/)
  assert.match(section, /Adicionar empresa para uma fonte nova ou Atualizar credencial após uma rotação/)
  assert.doesNotMatch(section, /localStorage|sessionStorage/)
})

test("hiding or changing the selected source also clears secret guidance", () => {
  const section = readFileSync(
    new URL("../src/features/platform-admin/components/connector-administration-section.tsx", import.meta.url),
    "utf8",
  )

  const clears = [...section.matchAll(/setOneTimeSecretPurpose\(null\)/g)]
  assert.ok(clears.length >= 3)
})
