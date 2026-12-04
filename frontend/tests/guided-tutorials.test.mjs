import { test } from "node:test"
import assert from "node:assert/strict"
import { readFileSync, readdirSync, statSync } from "node:fs"
import {
  canOpenTutorial,
  findGuidedTutorial,
  guidedTutorials,
  tutorialCatalog,
  tutorialForPath,
} from "../src/features/help/tutorials/tutorial-registry.ts"
import {
  advanceTutorial,
  findTutorialTarget,
  highlightBox,
  needsScroll,
  popoverPosition,
} from "../src/features/help/tutorials/tutorial-runner.ts"

// #701: tutorial guiado por tela, que só destaca e explica.

function read(path) {
  return readFileSync(new URL(`../src/${path}`, import.meta.url), "utf8")
}

function sources(dir = new URL("../src/", import.meta.url).pathname) {
  return readdirSync(dir).flatMap((name) => {
    const path = `${dir}/${name}`
    if (statSync(path).isDirectory()) return sources(path)
    return /\.tsx?$/.test(name) ? [readFileSync(path, "utf8")] : []
  })
}

test("route → the tutorial registered for that screen, null otherwise", () => {
  assert.equal(tutorialForPath("/financial-entries")?.id, "financial-entries")
  assert.equal(tutorialForPath("/financial-entries/")?.id, "financial-entries")
  assert.equal(tutorialForPath("/statements")?.id, "statements")
  assert.equal(tutorialForPath("/cash-flow/schedule")?.id, "cash-flow-schedule")
  assert.equal(tutorialForPath("/bank-accounts")?.id, "bank-accounts")
  assert.equal(tutorialForPath("/financial-categories")?.id, "financial-categories")
  assert.equal(tutorialForPath("/reports/balance")?.id, "managerial-balance-sheet")
  assert.equal(tutorialForPath("/reports/balance/adjustments")?.id, "managerial-balance-adjustments")
  assert.equal(tutorialForPath("/inventory"), null)
  assert.equal(tutorialForPath("/help/tutorials"), null)
  assert.equal(tutorialForPath("/financial-entries/extra"), null)
})

test("every guided tutorial points to a published route and to anchors that exist in the screens", () => {
  const router = read("app/router/app-router.tsx")
  const allSources = sources().join("\n")
  const ids = new Set()
  for (const tutorial of guidedTutorials) {
    assert.ok(!ids.has(tutorial.id), `duplicated ${tutorial.id}`)
    ids.add(tutorial.id)
    assert.match(router, new RegExp(`path="${tutorial.route.replaceAll("/", "\\/")}"`))
    assert.ok(tutorial.steps.length > 1)
    assert.ok(tutorial.permissions.length > 0)
    for (const step of tutorial.steps) {
      assert.ok(step.title && step.body)
      if (step.target) {
        assert.match(step.target, /^[a-z0-9-]+$/)
        assert.ok(
          allSources.includes(`data-tutorial-id="${step.target}"`) || allSources.includes(`tutorialId="${step.target}"`),
          `anchor ${step.target} not found`,
        )
      }
    }
  }
})

test("Anterior / Próximo / Concluir / Sair", () => {
  const run = { tutorialId: "statements", index: 0, total: 3 }
  assert.deepEqual(advanceTutorial(run, "previous"), run)
  const second = advanceTutorial(run, "next")
  assert.equal(second.index, 1)
  assert.equal(advanceTutorial(second, "previous").index, 0)
  const last = advanceTutorial(second, "next")
  assert.equal(last.index, 2)
  assert.equal(advanceTutorial(last, "next"), null)
  assert.equal(advanceTutorial(last, "finish"), null)
  assert.equal(advanceTutorial(second, "exit"), null)
})

function element(width, height, hidden = false) {
  return { getBoundingClientRect: () => ({ width, height }), closest: () => (hidden ? {} : null) }
}

test("missing, hidden or invalid targets resolve to null without throwing", () => {
  const empty = { querySelectorAll: () => [] }
  assert.equal(findTutorialTarget(empty, "statement-reconcile"), null)
  assert.equal(findTutorialTarget(empty, undefined), null)
  // Seletor malicioso ou malformado nunca chega ao querySelectorAll.
  let queried = false
  const spy = { querySelectorAll: () => { queried = true; return [] } }
  assert.equal(findTutorialTarget(spy, 'x"],body,[a="'), null)
  assert.equal(queried, false)

  const collapsed = element(0, 0)
  const inHidden = element(80, 20, true)
  const visible = element(80, 20)
  const root = { querySelectorAll: (selector) => {
    assert.equal(selector, '[data-tutorial-id="financial-entry-settle"]')
    return [collapsed, inHidden, visible]
  } }
  assert.equal(findTutorialTarget(root, "financial-entry-settle"), visible)
  assert.equal(findTutorialTarget({ querySelectorAll: () => [collapsed] }, "financial-entry-settle"), null)
})

test("highlight and popover stay inside the window; no target centers the popover", () => {
  const viewport = { width: 1000, height: 700 }
  assert.deepEqual(highlightBox({ top: 2, left: 2, width: 100, height: 20 }, viewport), { top: 4, left: 4, width: 112, height: 32 })
  const centered = popoverPosition(null, { width: 380, height: 200 }, viewport)
  assert.deepEqual(centered, { top: 250, left: 310 })
  const below = popoverPosition({ top: 100, bottom: 130, left: 900, width: 80 }, { width: 380, height: 200 }, viewport)
  assert.equal(below.top, 144)
  assert.ok(below.left + 380 <= 1000 - 12)
  const above = popoverPosition({ top: 600, bottom: 650, left: 10, width: 80 }, { width: 380, height: 200 }, viewport)
  assert.equal(above.top, 386)
})

test("the tutorial never clicks, submits, calls the API or runs code from a step", () => {
  for (const path of [
    "features/help/tutorials/tutorial-runner.ts",
    "features/help/tutorials/tutorial-provider.tsx",
    "features/help/tutorials/tutorial-registry.ts",
  ]) {
    const source = read(path)
    assert.doesNotMatch(source, /\.click\(|dispatchEvent|requestSubmit|\.submit\(|mutate\(|apiRequest|fetch\(|useMutation|useQueryClient/, path)
  }
  for (const tutorial of guidedTutorials) {
    for (const step of tutorial.steps) {
      assert.deepEqual(Object.keys(step).filter((key) => !["target", "title", "body"].includes(key)), [])
      for (const value of Object.values(step)) assert.equal(typeof value, "string")
    }
  }
  // A máscara não intercepta cliques: só o usuário age na tela.
  assert.match(read("styles/finemp-overrides.css"), /\.tour-mask\{[^}]*pointer-events:none/)
})

test("the global ▶ starts the current screen tutorial and falls back to the catalog", () => {
  const bar = read("components/layout/page-actions.tsx")
  assert.match(bar, /const candidate = tutorialForPath\(location\.pathname\)/)
  assert.match(bar, /canOpenTutorial\(candidate, hasPermission\)/)
  assert.match(bar, /tutorials\.start\(current\.id\)/)
  assert.match(bar, /navigate\("\/help\/tutorials"\)/)
  assert.match(bar, /aria-label=\{current \? `Iniciar o tutorial desta tela/)
  assert.match(read("components/layout/app-layout.tsx"), /<TutorialProvider>/)
})

test("the overlay is keyboard friendly and closes predictably", () => {
  const provider = read("features/help/tutorials/tutorial-provider.tsx")
  assert.match(provider, /role="dialog"/)
  assert.match(provider, /aria-labelledby=\{titleId\}/)
  assert.match(provider, /aria-label="Sair do tutorial"/)
  assert.match(provider, /event\.key === "Escape"/)
  assert.match(provider, /ArrowRight/)
  assert.match(provider, /primary\.current\?\.focus/)
  assert.match(provider, /target\?\.focus/)
  assert.match(provider, /scrollIntoView/)
  assert.match(provider, />\s*Sair\s*</)
  assert.match(provider, /last \? "Concluir" : "Próximo ▶"/)
  assert.match(provider, /◀ Anterior/)
  // Trocar de tela encerra o tutorial.
  assert.match(provider, /if \(run && activeRoute !== pathname\) setRun\(null\)/)
})

test("catalog keeps the text tutorials and offers only allowed guided starts", () => {
  assert.deepEqual(tutorialCatalog.map((item) => item.title), [
    "Migrar cadastros iniciais",
    "Preparar uma empresa para o primeiro lançamento",
    "Registrar pagamento ou recebimento",
    "Estornar uma baixa",
    "Conciliar um extrato",
    "Conferir o Balanço patrimonial",
  ])
  for (const item of tutorialCatalog) {
    assert.ok(item.steps.length >= 3)
    for (const guide of item.guides) assert.ok(findGuidedTutorial(guide.tutorialId), guide.tutorialId)
  }
  const page = read("features/help/pages/tutorials-page.tsx")
  assert.match(page, /tutorialCatalog\.map/)
  assert.match(page, /canOpenTutorial\(guided, hasPermission\)/)
  assert.match(page, /state: \{ startTutorial: guided\.id \}/)
  assert.match(page, /Iniciar tutorial/)

  const entries = findGuidedTutorial("financial-entries")
  assert.equal(canOpenTutorial(entries, (permission) => permission === "FINANCIAL_ENTRY_VIEW"), true)
  assert.equal(canOpenTutorial(entries, () => false), false)

  const balance = findGuidedTutorial("managerial-balance-sheet")
  const adjustments = findGuidedTutorial("managerial-balance-adjustments")
  assert.equal(canOpenTutorial(balance, (permission) => permission === "BALANCE_SHEET_VIEW"), true)
  assert.equal(canOpenTutorial(balance, (permission) => permission === "FINANCIAL_ENTRY_MANAGE"), false)
  assert.equal(canOpenTutorial(adjustments, (permission) => permission === "FINANCIAL_ENTRY_MANAGE"), true)
  assert.equal(canOpenTutorial(adjustments, (permission) => permission === "BALANCE_SHEET_VIEW"), false)
})

test("targets clipped horizontally (wide tables on narrow screens) are scrolled into view", () => {
  const viewport = { width: 400, height: 700 }
  assert.equal(needsScroll({ top: 200, bottom: 230, left: 120, right: 200 }, viewport), false)
  assert.equal(needsScroll({ top: 200, bottom: 230, left: 380, right: 460 }, viewport), true)
  assert.equal(needsScroll({ top: 200, bottom: 230, left: -40, right: 20 }, viewport), true)
  assert.equal(needsScroll({ top: 10, bottom: 40, left: 120, right: 200 }, viewport), true)
  // Fora da janela, o destaque nunca tem largura negativa.
  assert.equal(highlightBox({ top: 200, left: 900, width: 80, height: 30 }, viewport).width, 0)
  assert.match(readFileSync(new URL("../src/features/help/tutorials/tutorial-provider.tsx", import.meta.url), "utf8"), /inline: "nearest"/)
})
