import {
    useCallback,
    useEffect,
    useId,
    useLayoutEffect,
    useMemo,
    useRef,
    useState,
    type ReactNode,
} from "react"
import { useLocation, useNavigate } from "react-router"
import { useToast } from "../../../components/finemp/toast-context"
import { TutorialContext, readStartTutorial } from "./tutorial-context"
import { findGuidedTutorial, type GuidedTutorial } from "./tutorial-registry"
import {
    advanceTutorial,
    findTutorialTarget,
    highlightBox,
    isLastStep,
    needsScroll,
    popoverPosition,
    type Box,
    type TutorialCommand,
    type TutorialRun,
} from "./tutorial-runner"

const POPOVER_WIDTH = 380

/**
 * Tutorial guiado da tela atual (#701): máscara que destaca o alvo e um balão com
 * Anterior, Próximo, Concluir e Sair. Só explica: nunca clica nem altera dados.
 */
export function TutorialProvider({ children }: { children: ReactNode }) {
    const location = useLocation()
    const navigate = useNavigate()
    const showToast = useToast()
    const [run, setRun] = useState<TutorialRun | null>(null)
    const returnFocus = useRef<HTMLElement | null>(null)

    const start = useCallback((tutorialId: string) => {
        const tutorial = findGuidedTutorial(tutorialId)
        if (!tutorial || tutorial.steps.length === 0) return
        returnFocus.current = document.activeElement instanceof HTMLElement ? document.activeElement : null
        setRun({ tutorialId, index: 0, total: tutorial.steps.length })
    }, [])

    const close = useCallback((finished: boolean) => {
        setRun(null)
        if (finished) {
            showToast("Tutorial concluído. Você pode rever quando quiser pelo botão ▶ no topo.")
        }
        const target = returnFocus.current
        returnFocus.current = null
        window.setTimeout(() => target?.focus?.(), 0)
    }, [showToast])

    const command = useCallback((next: TutorialCommand) => {
        if (!run) return
        const following = advanceTutorial(run, next)
        if (following) {
            setRun(following)
        } else {
            close(next !== "exit")
        }
    }, [run, close])

    // Trocar de tela encerra o tutorial da tela anterior.
    const tutorial = run ? findGuidedTutorial(run.tutorialId) : null
    const activeRoute = tutorial?.route ?? null
    const pathname = location.pathname.replace(/\/+$/, "")
    const [lastPath, setLastPath] = useState(pathname)
    if (lastPath !== pathname) {
        setLastPath(pathname)
        if (run && activeRoute !== pathname) setRun(null)
    }

    // Iniciado pelo catálogo: a tela abre e o tutorial começa (uma vez por navegação).
    const requested = readStartTutorial(location.state)
    const [handledKey, setHandledKey] = useState<string | null>(null)
    if (requested && handledKey !== location.key) {
        setHandledKey(location.key)
        const requestedTutorial = findGuidedTutorial(requested)
        if (requestedTutorial && requestedTutorial.route === pathname && requestedTutorial.steps.length > 0) {
            setRun({ tutorialId: requestedTutorial.id, index: 0, total: requestedTutorial.steps.length })
        }
    }
    useEffect(() => {
        // Limpa o pedido do histórico para Voltar/Atualizar não reabrir o tutorial.
        if (requested) navigate(location.pathname + location.search, { replace: true, state: null })
    }, [requested, location.pathname, location.search, navigate])

    const controls = useMemo(
        () => ({ start, activeTutorialId: run?.tutorialId ?? null }),
        [start, run?.tutorialId],
    )

    return (
        <TutorialContext.Provider value={controls}>
            {children}
            {run && tutorial ? (
                <TutorialOverlay
                    key={`${run.tutorialId}-${run.index}`}
                    tutorial={tutorial}
                    run={run}
                    onCommand={command}
                />
            ) : null}
        </TutorialContext.Provider>
    )
}

function sameBox(a: Box | null, b: Box | null) {
    return a === b || (a !== null && b !== null
        && a.top === b.top && a.left === b.left && a.width === b.width && a.height === b.height)
}

function TutorialOverlay({
    tutorial,
    run,
    onCommand,
}: {
    tutorial: GuidedTutorial
    run: TutorialRun
    onCommand: (command: TutorialCommand) => void
}) {
    const step = tutorial.steps[run.index]
    const titleId = useId()
    const bodyId = useId()
    const popover = useRef<HTMLDivElement>(null)
    const primary = useRef<HTMLButtonElement>(null)
    const [box, setBox] = useState<Box | null>(null)
    const [anchor, setAnchor] = useState<{ top: number; bottom: number; left: number; width: number } | null>(null)
    const [position, setPosition] = useState<{ top: number; left: number } | null>(null)
    const last = isLastStep(run)
    const missing = Boolean(step.target) && box === null

    // Localiza o alvo, rola até ele uma vez e acompanha rolagem, redimensionamento e dados carregando.
    useEffect(() => {
        let scrolled = false
        const update = () => {
            const element = findTutorialTarget(document, step.target)
            if (!element) {
                setBox((current) => (current === null ? current : null))
                setAnchor(null)
                return
            }
            const rect = element.getBoundingClientRect()
            if (!scrolled) {
                scrolled = true
                // Também na horizontal: ações no fim de tabelas largas podem ficar cortadas no .tblwrap.
                if (needsScroll(rect, { width: window.innerWidth, height: window.innerHeight })) {
                    const reduce = window.matchMedia?.("(prefers-reduced-motion: reduce)").matches
                    element.scrollIntoView({
                        block: rect.height > window.innerHeight * 0.6 ? "start" : "center",
                        inline: "nearest",
                        behavior: reduce ? "auto" : "smooth",
                    })
                }
            }
            const next = highlightBox(rect, { width: window.innerWidth, height: window.innerHeight })
            setBox((current) => (sameBox(current, next) ? current : next))
            setAnchor((current) =>
                current && current.top === rect.top && current.bottom === rect.bottom
                    && current.left === rect.left && current.width === rect.width
                    ? current
                    : { top: rect.top, bottom: rect.bottom, left: rect.left, width: rect.width },
            )
        }
        update()
        const timer = window.setInterval(update, 300)
        window.addEventListener("resize", update)
        window.addEventListener("scroll", update, true)
        return () => {
            window.clearInterval(timer)
            window.removeEventListener("resize", update)
            window.removeEventListener("scroll", update, true)
        }
    }, [step.target])

    useLayoutEffect(() => {
        const element = popover.current
        if (!element) return
        const viewport = { width: window.innerWidth, height: window.innerHeight }
        const size = { width: Math.min(POPOVER_WIDTH, viewport.width - 24), height: element.offsetHeight }
        const next = popoverPosition(anchor, size, viewport)
        setPosition((current) => (current && current.top === next.top && current.left === next.left ? current : next))
    }, [anchor, missing])

    // Foco no botão principal a cada passo, para seguir só com o teclado.
    useEffect(() => {
        primary.current?.focus({ preventScroll: true })
    }, [])

    useEffect(() => {
        function onKeyDown(event: KeyboardEvent) {
            if (event.key === "Escape") {
                event.preventDefault()
                event.stopPropagation()
                onCommand("exit")
            } else if (event.key === "ArrowRight" && !isTyping(event.target)) {
                onCommand("next")
            } else if (event.key === "ArrowLeft" && !isTyping(event.target)) {
                onCommand("previous")
            }
        }
        document.addEventListener("keydown", onKeyDown, true)
        return () => document.removeEventListener("keydown", onKeyDown, true)
    }, [onCommand])

    const progress = `${run.index + 1} de ${run.total}`

    return (
        <>
            <div
                className="tour-mask"
                aria-hidden="true"
                style={box ?? { top: "50%", left: "50%", width: 0, height: 0 }}
            />
            <div
                ref={popover}
                className="tour-box"
                role="dialog"
                aria-modal="false"
                aria-labelledby={titleId}
                aria-describedby={bodyId}
                data-testid="tutorial-popover"
                style={{
                    width: `min(${POPOVER_WIDTH}px, calc(100vw - 24px))`,
                    ...(position ?? { top: "50%", left: "50%", transform: "translate(-50%, -50%)" }),
                }}
            >
                <div className="tb-top">
                    <span className="tb-n">{tutorial.title} · {progress}</span>
                    <button
                        type="button"
                        className="tb-x"
                        aria-label="Sair do tutorial"
                        onClick={() => onCommand("exit")}
                    >
                        ✕
                    </button>
                </div>
                <b className="tb-t" id={titleId}>{step.title}</b>
                <div className="tb-x2" id={bodyId} aria-live="polite">
                    {step.body}
                    {missing ? (
                        <p className="help">
                            Este item não aparece agora: pode depender da sua permissão ou de haver dados nesta tela.
                        </p>
                    ) : null}
                </div>
                <div
                    className="tb-bar"
                    role="progressbar"
                    aria-label="Progresso do tutorial"
                    aria-valuemin={1}
                    aria-valuemax={run.total}
                    aria-valuenow={run.index + 1}
                    aria-valuetext={progress}
                >
                    <div style={{ width: `${((run.index + 1) / run.total) * 100}%` }} />
                </div>
                <div className="tb-ctl">
                    <button
                        type="button"
                        className="btn sec sm"
                        disabled={run.index === 0}
                        onClick={() => onCommand("previous")}
                    >
                        ◀ Anterior
                    </button>
                    <button
                        type="button"
                        className="btn sec sm"
                        onClick={() => onCommand("exit")}
                    >
                        Sair
                    </button>
                    <button
                        ref={primary}
                        type="button"
                        className="btn sm"
                        onClick={() => onCommand(last ? "finish" : "next")}
                    >
                        {last ? "Concluir" : "Próximo ▶"}
                    </button>
                </div>
            </div>
        </>
    )
}

function isTyping(target: EventTarget | null) {
    return target instanceof HTMLElement
        && (target.isContentEditable || ["INPUT", "SELECT", "TEXTAREA"].includes(target.tagName))
}
