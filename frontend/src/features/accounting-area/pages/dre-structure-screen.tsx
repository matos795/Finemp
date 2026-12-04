import { useMemo, useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiErrorStatus } from "../../../lib/api/api-errors"
import { useAccountingContext } from "../accounting-context"
import { useAccountingToast } from "../accounting-toast"
import {
    createDreClassification,
    listDreCatalog,
    setDreClassificationActive,
    updateDreClassification,
    type DreCatalogEntry,
} from "../api/accounting-data-api"
import { useSessionUserId } from "../hooks/use-accounting-area-queries"
import { accountingQueryKey } from "../lib/query-keys"

type Draft = {
    id: string | null
    dreClassification: string
    dreOpenClassification: string
    ebitdaClassification: string
    version: number | null
}

const EMPTY: Draft = {
    id: null,
    dreClassification: "",
    dreOpenClassification: "",
    ebitdaClassification: "",
    version: null,
}

export function DreStructureScreen() {
    const { company, companyGrant } = useAccountingContext()
    const toast = useAccountingToast()
    const queryClient = useQueryClient()
    const userId = useSessionUserId()
    const companyId = company?.companyId ?? null
    const permissions = companyGrant?.permissions ?? []
    const canRead =
        permissions.includes("ACCOUNT_CLASSIFICATION_VIEW") ||
        permissions.includes("ACCOUNT_CLASSIFICATION_MANAGE")
    const canManage = permissions.includes("ACCOUNT_CLASSIFICATION_MANAGE")
    const [draft, setDraft] = useState<Draft>(EMPTY)
    const [query, setQuery] = useState("")
    const [showInactive, setShowInactive] = useState(false)

    const catalog = useQuery({
        queryKey: accountingQueryKey(userId, "dre-catalog-management", companyId),
        queryFn: () => listDreCatalog(companyId as string, null),
        enabled: companyId !== null && canRead,
        retry: false,
    })

    const invalidate = async () => {
        await queryClient.invalidateQueries({
            queryKey: accountingQueryKey(userId, "dre-catalog-management", companyId),
        })
        await queryClient.invalidateQueries({
            queryKey: accountingQueryKey(userId, "dre-catalog"),
        })
    }

    const save = useMutation({
        mutationFn: async () => {
            if (!companyId) throw new Error("company required")
            const values = {
                dreClassification: draft.dreClassification,
                dreOpenClassification: draft.dreOpenClassification,
                ebitdaClassification: draft.ebitdaClassification,
            }
            if (draft.id && draft.version !== null) {
                return updateDreClassification(companyId, draft.id, {
                    ...values,
                    expectedVersion: draft.version,
                })
            }
            return createDreClassification(companyId, values)
        },
        onSuccess: async () => {
            setDraft(EMPTY)
            toast("Estrutura da DRE salva.", "ok")
            await invalidate()
        },
        onError: (error) => {
            const status = apiErrorStatus(error)
            toast(
                status === 409
                    ? "A classificação mudou em outra sessão. Atualize e tente novamente."
                    : status === 403
                      ? "Sem permissão para alterar a Estrutura da DRE."
                      : "Não foi possível salvar a classificação.",
                "err",
            )
        },
    })

    const toggle = useMutation({
        mutationFn: (entry: DreCatalogEntry) =>
            setDreClassificationActive(
                companyId as string,
                entry.id,
                !entry.active,
                entry.version,
            ),
        onSuccess: async (entry) => {
            toast(entry.active ? "Classificação reativada." : "Classificação desativada.", "ok")
            await invalidate()
        },
        onError: (error) =>
            toast(
                apiErrorStatus(error) === 409
                    ? "A classificação mudou em outra sessão. Atualize e tente novamente."
                    : "Não foi possível alterar o status da classificação.",
                "err",
            ),
    })

    const filtered = useMemo(() => {
        const normalized = query.trim().toLocaleLowerCase("pt-BR")
        return (catalog.data ?? []).filter((entry) => {
            if (!showInactive && !entry.active) return false
            if (!normalized) return true
            return [entry.dreClassification, entry.dreOpenClassification, entry.ebitdaClassification]
                .some((value) => value.toLocaleLowerCase("pt-BR").includes(normalized))
        })
    }, [catalog.data, query, showInactive])

    if (!company) {
        return <div className="empty">Escolha uma empresa no filtro do cabeçalho.</div>
    }

    if (!canRead) {
        return <div className="empty">Sem acesso à Estrutura da DRE.</div>
    }

    return (
        <section id="p-dreestr" className="grid" style={{ gap: 18 }}>
            <div className="panel">
                <h2>Estrutura da DRE</h2>
                <p className="help">
                    Catálogo gerencial global da FINEMP. As empresas reutilizam esta estrutura; o vínculo de cada
                    conta contábil continua específico da empresa/origem. Desativar uma linha impede novos vínculos,
                    mas preserva classificações históricas.
                </p>
            </div>

            {canManage && (
                <div className="panel">
                    <h3>{draft.id ? "Editar classificação" : "Nova classificação"}</h3>
                    <div className="grid" style={{ gap: 8 }}>
                        <input
                            className="search"
                            placeholder="DRE"
                            maxLength={255}
                            value={draft.dreClassification}
                            onChange={(event) => setDraft({ ...draft, dreClassification: event.target.value })}
                        />
                        <input
                            className="search"
                            placeholder="DRE ABERTA"
                            maxLength={255}
                            value={draft.dreOpenClassification}
                            onChange={(event) => setDraft({ ...draft, dreOpenClassification: event.target.value })}
                        />
                        <input
                            className="search"
                            placeholder="EBITDA / grupo"
                            maxLength={255}
                            value={draft.ebitdaClassification}
                            onChange={(event) => setDraft({ ...draft, ebitdaClassification: event.target.value })}
                        />
                    </div>
                    <div className="mact" style={{ marginTop: 12 }}>
                        {draft.id && (
                            <button type="button" className="btn sec" onClick={() => setDraft(EMPTY)}>
                                Cancelar
                            </button>
                        )}
                        <button
                            type="button"
                            className="btn primary"
                            disabled={
                                save.isPending ||
                                !draft.dreClassification.trim() ||
                                !draft.dreOpenClassification.trim() ||
                                !draft.ebitdaClassification.trim()
                            }
                            onClick={() => save.mutate()}
                        >
                            {save.isPending ? "Salvando…" : draft.id ? "Salvar alterações" : "Adicionar classificação"}
                        </button>
                    </div>
                </div>
            )}

            <div className="panel">
                <div className="toolbar">
                    <div className="l">
                        <h3 style={{ margin: 0 }}>Catálogo FINEMP</h3>
                        <label>
                            <input
                                type="checkbox"
                                checked={showInactive}
                                onChange={(event) => setShowInactive(event.target.checked)}
                            />{" "}
                            Mostrar inativas
                        </label>
                    </div>
                    <input
                        className="search"
                        type="search"
                        placeholder="Buscar DRE, abertura ou grupo…"
                        value={query}
                        onChange={(event) => setQuery(event.target.value)}
                    />
                </div>

                {catalog.isLoading ? (
                    <div className="empty">Carregando…</div>
                ) : catalog.isError ? (
                    <div className="empty">Não foi possível carregar o catálogo.</div>
                ) : filtered.length === 0 ? (
                    <div className="empty">
                        {catalog.data?.length
                            ? "Nenhuma classificação para este filtro."
                            : "Catálogo ainda vazio. Cadastre a primeira classificação ou importe o padrão pelo Gestão/PlanoQ."}
                    </div>
                ) : (
                    <div className="tbl-wrap">
                        <table>
                            <thead>
                                <tr>
                                    <th>DRE</th>
                                    <th>DRE ABERTA</th>
                                    <th>EBITDA / grupo</th>
                                    <th>Status</th>
                                    <th />
                                </tr>
                            </thead>
                            <tbody>
                                {filtered.map((entry) => (
                                    <tr key={entry.id}>
                                        <td>{entry.dreClassification}</td>
                                        <td>{entry.dreOpenClassification}</td>
                                        <td>{entry.ebitdaClassification}</td>
                                        <td>
                                            <span className={entry.active ? "tag ok" : "tag pend"}>
                                                {entry.active ? "Ativa" : "Inativa"}
                                            </span>
                                            {entry.systemSeed && <span className="tag est"> Padrão FINEMP</span>}
                                        </td>
                                        <td>
                                            {canManage && (
                                                <div className="mact">
                                                    <button
                                                        type="button"
                                                        className="btn sq"
                                                        onClick={() =>
                                                            setDraft({
                                                                id: entry.id,
                                                                dreClassification: entry.dreClassification,
                                                                dreOpenClassification: entry.dreOpenClassification,
                                                                ebitdaClassification: entry.ebitdaClassification,
                                                                version: entry.version,
                                                            })
                                                        }
                                                    >
                                                        Editar
                                                    </button>
                                                    <button
                                                        type="button"
                                                        className="btn sec sq"
                                                        disabled={toggle.isPending}
                                                        onClick={() => toggle.mutate(entry)}
                                                    >
                                                        {entry.active ? "Desativar" : "Reativar"}
                                                    </button>
                                                </div>
                                            )}
                                        </td>
                                    </tr>
                                ))}
                            </tbody>
                        </table>
                    </div>
                )}
            </div>
        </section>
    )
}
