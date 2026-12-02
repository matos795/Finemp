import { useNavigate } from "react-router"
import { useCompanyAccess } from "../../companies/company-access-context"
import {
    canOpenTutorial,
    findGuidedTutorial,
    tutorialCatalog,
} from "../tutorials/tutorial-registry"

/**
 * Catálogo de tutoriais (Ajuda › Tutoriais guiados). Também é o destino do
 * botão ▶ nas telas que ainda não têm tutorial guiado (#701).
 */
export function TutorialsPage() {
    const navigate = useNavigate()
    const { hasPermission } = useCompanyAccess()

    return (
        <section className="mbox">
            <h1>Tutoriais guiados</h1>
            <p className="help">
                Passos curtos para executar os fluxos atualmente disponíveis. Em cada tela, o botão ▶ no topo
                mostra o tutorial dela: ele só destaca e explica, nunca executa nada por você.
            </p>
            <div style={{ display: "grid", gap: 12 }}>
                {tutorialCatalog.map((tutorial) => {
                    const guides = tutorial.guides.flatMap((guide) => {
                        const guided = findGuidedTutorial(guide.tutorialId)
                        return guided && canOpenTutorial(guided, hasPermission) ? [{ guide, guided }] : []
                    })

                    return (
                        <article className="card" key={tutorial.title}>
                            <h2>{tutorial.title}</h2>
                            <ol>
                                {tutorial.steps.map((step) => (
                                    <li key={step}>{step}</li>
                                ))}
                            </ol>
                            {guides.length > 0 ? (
                                <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: 8 }}>
                                    {guides.map(({ guide, guided }) => (
                                        <button
                                            key={guide.tutorialId}
                                            type="button"
                                            className="btn sec sm"
                                            aria-label={`Iniciar tutorial: ${guide.label} (${tutorial.title})`}
                                            onClick={() =>
                                                navigate(guided.route, { state: { startTutorial: guided.id } })
                                            }
                                        >
                                            ▶ Iniciar tutorial: {guide.label}
                                        </button>
                                    ))}
                                </div>
                            ) : null}
                        </article>
                    )
                })}
            </div>
        </section>
    )
}
