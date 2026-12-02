/**
 * Estado e localização de alvos do tutorial guiado (#701).
 *
 * Só leitura do DOM: localiza e mede elementos marcados com `data-tutorial-id`.
 * Nada aqui clica, dispara eventos ou chama a API.
 */

export interface TutorialRun {
    tutorialId: string
    index: number
    total: number
}

export type TutorialCommand = "next" | "previous" | "finish" | "exit"

/** Próximo estado; null encerra o tutorial (Concluir, Sair ou Próximo no último passo). */
export function advanceTutorial(run: TutorialRun, command: TutorialCommand): TutorialRun | null {
    switch (command) {
        case "previous":
            return { ...run, index: Math.max(0, run.index - 1) }
        case "next":
            return run.index + 1 >= run.total ? null : { ...run, index: run.index + 1 }
        case "finish":
        case "exit":
            return null
    }
}

export function isLastStep(run: TutorialRun) {
    return run.index >= run.total - 1
}

interface Measurable {
    getBoundingClientRect(): { width: number; height: number }
    closest(selector: string): unknown
}

function isVisible(element: Measurable) {
    const rect = element.getBoundingClientRect()
    return rect.width > 0 && rect.height > 0 && !element.closest("[hidden]")
}

/**
 * Primeiro elemento visível com o `data-tutorial-id` informado.
 * Retorna null quando o alvo não existe (permissão, estado da tela ou dados ausentes).
 */
export function findTutorialTarget<T extends Measurable>(
    root: { querySelectorAll(selector: string): ArrayLike<T> },
    target: string | undefined,
): T | null {
    if (!target || !/^[a-z0-9-]+$/.test(target)) return null
    const candidates = Array.from(root.querySelectorAll(`[data-tutorial-id="${target}"]`))
    return candidates.find((candidate) => isVisible(candidate)) ?? null
}

export interface Box {
    top: number
    left: number
    width: number
    height: number
}

const PADDING = 6
const MARGIN = 4

/** Área destacada ao redor do alvo, limitada à janela. */
export function highlightBox(
    rect: { top: number; left: number; width: number; height: number },
    viewport: { width: number; height: number },
): Box {
    const top = Math.max(MARGIN, rect.top - PADDING)
    const left = Math.max(MARGIN, rect.left - PADDING)
    return {
        top,
        left,
        width: Math.max(0, Math.min(viewport.width - left - MARGIN, rect.width + PADDING * 2)),
        height: Math.max(0, Math.min(viewport.height - top - MARGIN, rect.height + PADDING * 2)),
    }
}

/** O alvo precisa rolar quando está fora (ou cortado) da área visível, na vertical ou na horizontal. */
export function needsScroll(
    rect: { top: number; bottom: number; left: number; right: number },
    viewport: { width: number; height: number },
) {
    return rect.top < 70 || rect.bottom > viewport.height - 40 || rect.left < 0 || rect.right > viewport.width
}

/** Posição do balão: abaixo do alvo, acima se não couber, ou centralizado sem alvo. */
export function popoverPosition(
    rect: { top: number; bottom: number; left: number; width: number } | null,
    popover: { width: number; height: number },
    viewport: { width: number; height: number },
) {
    if (!rect) {
        return {
            top: Math.max(10, (viewport.height - popover.height) / 2),
            left: Math.max(12, (viewport.width - popover.width) / 2),
        }
    }
    let top = rect.bottom + 14
    if (top + popover.height > viewport.height - 10) top = rect.top - popover.height - 14
    if (top < 10) top = Math.min(viewport.height - popover.height - 10, Math.max(10, rect.top + 20))
    const left = Math.min(
        viewport.width - popover.width - 12,
        Math.max(12, rect.left + rect.width / 2 - popover.width / 2),
    )
    return { top, left }
}
