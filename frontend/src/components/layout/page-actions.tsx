import { useLocation, useNavigate } from "react-router"
import { useCompanyAccess } from "../../features/companies/company-access-context"
import { useTutorial } from "../../features/help/tutorials/tutorial-context"
import { canOpenTutorial, tutorialForPath } from "../../features/help/tutorials/tutorial-registry"
import { HeaderAlerts } from "./header-alerts"

/**
 * Ações da barra do protótipo homologado (.barra-acoes): o espaço das ações
 * da tela atual, suporte no WhatsApp, Tutorial e Alertas de títulos vencidos (#672).
 *
 * O botão ▶ inicia o tutorial guiado da tela atual quando ela tem um (#701);
 * nas demais telas abre o catálogo em Ajuda › Tutoriais.
 */
export function PageActions({
    onSlotChange,
}: {
    /** Recebe o espaço onde a tela atual coloca suas próprias ações. */
    onSlotChange: (slot: HTMLElement | null) => void
}) {
    const location = useLocation()
    const navigate = useNavigate()
    const { hasPermission } = useCompanyAccess()
    const tutorials = useTutorial()
    const candidate = tutorialForPath(location.pathname)
    const current = candidate && canOpenTutorial(candidate, hasPermission) ? candidate : null

    return (
        <div className="barra-acoes">
            <span
                ref={onSlotChange}
                style={{ display: "contents" }}
            />

            <a
                className="icobtn zap"
                href="https://wa.me/551150266712"
                target="_blank"
                rel="noopener noreferrer"
                title="Suporte FINEMP no WhatsApp – (11) 5026-6712"
                aria-label="Falar com o suporte FINEMP no WhatsApp"
            >
                <svg
                    width="20"
                    height="20"
                    viewBox="0 0 24 24"
                    aria-hidden="true"
                >
                    <path
                        fill="currentColor"
                        d="M12 2a10 10 0 00-8.6 15.1L2 22l5-1.3A10 10 0 1012 2zm0 18.2a8.2 8.2 0 01-4.2-1.2l-.3-.2-3 .8.8-2.9-.2-.3A8.2 8.2 0 1112 20.2zm4.5-6.1c-.2-.1-1.5-.7-1.7-.8s-.4-.1-.6.1-.7.8-.8 1-.3.2-.5.1a6.7 6.7 0 01-3.3-2.9c-.3-.4.2-.4.7-1.3.1-.2 0-.3 0-.4l-.8-1.8c-.2-.5-.4-.4-.6-.4h-.5a1 1 0 00-.7.3 3 3 0 00-.9 2.2 5.2 5.2 0 001.1 2.7 11.8 11.8 0 004.5 4c1.7.7 2.3.8 3.2.6a2.7 2.7 0 001.8-1.3 2.2 2.2 0 00.2-1.3c-.1-.1-.3-.2-.5-.3z"
                    />
                </svg>
            </a>

            <button
                type="button"
                className="icobtn"
                title={current ? `Tutorial desta tela: ${current.title}` : "Tutoriais do FINEMP"}
                aria-label={current ? `Iniciar o tutorial desta tela: ${current.title}` : "Abrir os tutoriais do FINEMP"}
                aria-pressed={tutorials.activeTutorialId !== null && tutorials.activeTutorialId === current?.id}
                onClick={() => {
                    if (current) {
                        tutorials.start(current.id)
                    } else {
                        navigate("/help/tutorials")
                    }
                }}
            >
                <svg
                    width="20"
                    height="20"
                    viewBox="0 0 20 20"
                    aria-hidden="true"
                >
                    <circle
                        cx="10"
                        cy="10"
                        r="7.5"
                        fill="none"
                        stroke="currentColor"
                        strokeWidth="1.7"
                    />
                    <path
                        d="M8.3 6.9v6.2l5-3.1z"
                        fill="currentColor"
                    />
                </svg>
            </button>

            <HeaderAlerts />
        </div>
    )
}
