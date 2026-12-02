import { createContext, useContext } from "react"

export interface TutorialControls {
    /** Inicia o tutorial guiado informado na tela atual. */
    start: (tutorialId: string) => void
    activeTutorialId: string | null
}

export const TutorialContext = createContext<TutorialControls | null>(null)

export function useTutorial() {
    const controls = useContext(TutorialContext)
    if (!controls) {
        throw new Error("useTutorial must be used inside TutorialProvider")
    }
    return controls
}

/** Estado de navegação usado pelo catálogo para iniciar o tutorial ao abrir a tela. */
export interface StartTutorialState {
    startTutorial: string
}

export function readStartTutorial(state: unknown): string | null {
    if (typeof state !== "object" || state === null || !("startTutorial" in state)) return null
    const value = (state as { startTutorial: unknown }).startTutorial
    return typeof value === "string" ? value : null
}
