import { useEffect, useState } from "react"
import type { FormEvent } from "react"
import {
    useMutation,
    useQuery,
    useQueryClient,
} from "@tanstack/react-query"
import { ApiError } from "../../../lib/api/api-client"
import { useCompanyPage } from "../../../lib/api/use-company-page"
import { useCompanyAccess } from "../../companies/company-access-context"
import {
    createResultCenter,
    listResultCenters,
    updateResultCenter,
    type ResultCenter,
    type ResultCenterType,
    createSuggestedResultCenterPlan,
    deleteResultCenter,
    getResultCenterSettingsState,
    updateResultCenterSettings,
} from "../api/result-center-api"
import { ConfirmDialog } from "../../../components/finemp/confirm-dialog"
import { centerDeletionMessage, resultCenterErrorMessage } from "../lib/result-center-admin"
import { ResultCenterImportDialog } from "../components/result-center-import-dialog"

const PAGE_SIZE = 50

function messageFor(error: unknown) {
    if (error instanceof ApiError && error.status === 409) {
        return "O centro foi alterado por outra operação ou conflita com a estrutura atual. Atualize a lista e tente novamente."
    }

    if (error instanceof ApiError && error.status === 403) {
        return "Seu usuário não possui permissão para administrar centros de resultado."
    }

    return "Não foi possível concluir a operação."
}

interface EditorProps {
    center: ResultCenter
    busy: boolean
    onSave: (input: {
        name: string
        active: boolean
        type: ResultCenterType
    }) => Promise<void>
}

function ResultCenterEditor({
    center,
    busy,
    onSave,
}: EditorProps) {
    const [name, setName] = useState(center.name)
    const [active, setActive] = useState(center.active)
    const [type, setType] = useState<ResultCenterType>(center.type)

    return (
        <div style={{ display: "grid", gap: 8 }}>
            <div className="fl">
                <label htmlFor="center-edit-name">Nome</label>
                <input
                    id="center-edit-name"
                    value={name}
                    onChange={(event) => setName(event.target.value)}
                />
            </div>

            <div className="fl">
                <label htmlFor="center-edit-type">Tipo</label>
                <select
                    id="center-edit-type"
                    value={type}
                    onChange={(event) =>
                        setType(event.target.value as ResultCenterType)
                    }
                >
                    <option value="ANALYTICAL">Analítico</option>
                    <option value="GROUP">Grupo</option>
                </select>
            </div>

            <label>
                <input
                    type="checkbox"
                    checked={active}
                    onChange={(event) => setActive(event.target.checked)}
                />{" "}
                Ativo
            </label>

            <button
                className="btn"
                type="button"
                disabled={busy || !name.trim()}
                onClick={() =>
                    void onSave({
                        name: name.trim(),
                        active,
                        type,
                    })
                }
            >
                Salvar alterações
            </button>
        </div>
    )
}

function ResultCentersForCompany({
    companyId,
    canManage,
}: {
    companyId: string
    canManage: boolean
}) {
    const queryClient = useQueryClient()
    const [query, setQuery] = useState("")
    const [search, setSearch] = useState("")
    // Busca nova começa da página 1 (useCompanyPage zera ao mudar a chave).
    const [page, setPage] = useCompanyPage(companyId, search)
    const [selectedId, setSelectedId] = useState("")
    const [newCode, setNewCode] = useState("")
    const [newName, setNewName] = useState("")
    const [newType, setNewType] =
        useState<ResultCenterType>("ANALYTICAL")
    const [mutationBusy, setMutationBusy] = useState(false)
    const [mutationError, setMutationError] = useState("")
    const [message, setMessage] = useState("")
    const [confirming, setConfirming] = useState<"delete" | "plan" | null>(null)
    const [importOpen, setImportOpen] = useState(false)

    // Configuração "exigir centro" (#609): a mesma consulta que o diálogo de lançamento lê.
    const settingsKey = ["companies", companyId, "result-centers", "settings"] as const
    const settingsQuery = useQuery({
        queryKey: settingsKey,
        queryFn: () => getResultCenterSettingsState(companyId),
        retry: false,
    })
    const settingsMutation = useMutation({
        mutationFn: (requireResultCenter: boolean) =>
            updateResultCenterSettings(companyId, requireResultCenter, settingsQuery.data?.version ?? null),
        onSuccess: (_, requireResultCenter) =>
            setMessage(
                requireResultCenter
                    ? "Lançamentos novos passam a exigir centro de resultado."
                    : "Centro de resultado deixa de ser obrigatório nos lançamentos novos.",
            ),
        onError: (caught) => setMutationError(resultCenterErrorMessage(caught)),
        onSettled: () => queryClient.invalidateQueries({ queryKey: settingsKey }),
    })

    async function runAndRefresh(action: () => Promise<string>) {
        setMutationBusy(true)
        setMutationError("")
        setMessage("")

        try {
            setMessage(await action())
            setSelectedId("")
            await queryClient.invalidateQueries({ queryKey: ["result-centers", companyId] })
        } catch (caught) {
            setMutationError(resultCenterErrorMessage(caught))
        } finally {
            setMutationBusy(false)
            setConfirming(null)
        }
    }

    const centersQuery = useQuery({
        queryKey: ["result-centers", companyId, search, page] as const,
        queryFn: () =>
            listResultCenters(
                companyId,
                search,
                page,
                PAGE_SIZE,
            ),
        retry: false,
    })

    const result = centersQuery.data

    // Depois de excluir, a página atual pode deixar de existir: volta para a última válida.
    const totalPages = result?.totalPages
    useEffect(() => {
        if (totalPages !== undefined && page > 0 && page >= totalPages) {
            setPage(Math.max(totalPages - 1, 0))
        }
    }, [totalPages, page, setPage])
    const selected =
        result?.items.find((center) => center.id === selectedId) ??
        result?.items[0] ??
        null
    const queryError = centersQuery.error
        ? messageFor(centersQuery.error)
        : ""
    const busy = centersQuery.isFetching || mutationBusy

    function submitSearch(event: FormEvent<HTMLFormElement>) {
        event.preventDefault()
        setPage(0)
        setSelectedId("")
        setSearch(query.trim())
    }

    async function create(event: FormEvent<HTMLFormElement>) {
        event.preventDefault()
        if (!canManage) return

        setMutationBusy(true)
        setMutationError("")
        setMessage("")

        try {
            await createResultCenter(companyId, {
                code: newCode.trim(),
                name: newName.trim(),
                type: newType,
            })
            setNewCode("")
            setNewName("")
            setNewType("ANALYTICAL")
            setPage(0)
            setSelectedId("")
            setMessage("Centro de resultado criado.")
            await queryClient.invalidateQueries({
                queryKey: ["result-centers", companyId],
            })
        } catch (caught) {
            setMutationError(messageFor(caught))
        } finally {
            setMutationBusy(false)
        }
    }

    async function save(
        center: ResultCenter,
        input: {
            name: string
            active: boolean
            type: ResultCenterType
        },
    ) {
        if (!canManage) return

        setMutationBusy(true)
        setMutationError("")
        setMessage("")

        try {
            await updateResultCenter(
                companyId,
                center.id,
                {
                    ...input,
                    expectedVersion: center.version,
                },
            )
            setMessage("Centro de resultado atualizado.")
            await queryClient.invalidateQueries({
                queryKey: ["result-centers", companyId],
            })
        } catch (caught) {
            setMutationError(messageFor(caught))
        } finally {
            setMutationBusy(false)
        }
    }

    return (
        <div>
            <section className="mbox">
                <h1>Centros de resultado</h1>
                <p className="help">
                    Estrutura usada para segmentar a operação financeira.
                    Código e hierarquia seguem o contrato do backend; o
                    frontend não infere parentesco nem regras financeiras.
                </p>

                {canManage ? (
                    <div style={{ marginBottom: 12 }}>
                        <button
                            type="button"
                            className="btn sec"
                            onClick={() => setImportOpen(true)}
                        >
                            Importar CSV
                        </button>
                    </div>
                ) : null}

                <form
                    onSubmit={submitSearch}
                    style={{
                        display: "flex",
                        gap: 8,
                        flexWrap: "wrap",
                    }}
                >
                    <input
                        value={query}
                        onChange={(event) =>
                            setQuery(event.target.value)
                        }
                        placeholder="Buscar por código ou nome"
                    />
                    <button
                        className="btn sec"
                        type="submit"
                        disabled={busy}
                    >
                        Buscar
                    </button>
                </form>

                {message && (
                    <div className="alert i">{message}</div>
                )}
                {(queryError || mutationError) && (
                    <div className="alert e">
                        {mutationError || queryError}
                    </div>
                )}
            </section>

            <section className="mbox">
                <label className="chk">
                    <input
                        type="checkbox"
                        checked={settingsQuery.data?.requireResultCenter ?? false}
                        disabled={!canManage || !settingsQuery.isSuccess || settingsMutation.isPending}
                        onChange={(event) => {
                            setMutationError("")
                            setMessage("")
                            settingsMutation.mutate(event.target.checked)
                        }}
                    />{" "}
                    Exigir centro de resultado nos lançamentos
                </label>
                <p className="help">
                    Vale para lançamentos novos: a janela de lançamento passa a pedir o centro.
                    {canManage ? "" : " Seu acesso é somente de consulta."}
                </p>
            </section>

            {canManage && !search && result && result.totalItems === 0 && (
                <section className="mbox">
                    <h2>Plano sugerido</h2>
                    <p className="help">
                        A empresa ainda não tem centros de resultado. Você pode aplicar o plano inicial
                        sugerido pelo FINEMP (grupos e centros analíticos) e ajustar depois.
                    </p>
                    <button
                        type="button"
                        className="btn"
                        disabled={busy}
                        onClick={() => setConfirming("plan")}
                    >
                        Aplicar plano sugerido
                    </button>
                </section>
            )}

            {canManage && (
                <section className="mbox">
                    <h2>Novo centro</h2>
                    <form
                        onSubmit={create}
                        style={{ display: "grid", gap: 8 }}
                    >
                        <div className="fl">
                            <label htmlFor="center-code">
                                Código
                            </label>
                            <input
                                id="center-code"
                                value={newCode}
                                onChange={(event) =>
                                    setNewCode(event.target.value)
                                }
                                placeholder="Ex.: 1 ou 1.1"
                                required
                            />
                        </div>

                        <div className="fl">
                            <label htmlFor="center-name">
                                Nome
                            </label>
                            <input
                                id="center-name"
                                value={newName}
                                onChange={(event) =>
                                    setNewName(event.target.value)
                                }
                                required
                            />
                        </div>

                        <div className="fl">
                            <label htmlFor="center-type">
                                Tipo
                            </label>
                            <select
                                id="center-type"
                                value={newType}
                                onChange={(event) =>
                                    setNewType(
                                        event.target.value as ResultCenterType,
                                    )
                                }
                            >
                                <option value="ANALYTICAL">
                                    Analítico
                                </option>
                                <option value="GROUP">
                                    Grupo
                                </option>
                            </select>
                        </div>

                        <button
                            className="btn"
                            type="submit"
                            disabled={
                                busy ||
                                !newCode.trim() ||
                                !newName.trim()
                            }
                        >
                            Criar centro
                        </button>
                    </form>
                </section>
            )}

            <section className="mbox">
                <h2>Estrutura</h2>

                {centersQuery.isLoading && (
                    <p>Carregando...</p>
                )}

                {!centersQuery.isLoading &&
                    result?.items.length === 0 && (
                        <p>Nenhum centro encontrado.</p>
                    )}

                <div style={{ display: "grid", gap: 8 }}>
                    {result?.items.map((center) => (
                        <button
                            key={center.id}
                            type="button"
                            className="card"
                            aria-pressed={
                                selected?.id === center.id
                            }
                            onClick={() =>
                                setSelectedId(center.id)
                            }
                            style={{
                                textAlign: "left",
                                width: "100%",
                                cursor: "pointer",
                            }}
                        >
                            <strong>
                                {center.code} — {center.name}
                            </strong>
                            <div>
                                {center.type === "GROUP"
                                    ? "Grupo"
                                    : "Analítico"}
                            </div>
                            <small>
                                {center.active
                                    ? "Ativo"
                                    : "Inativo"}
                            </small>
                        </button>
                    ))}
                </div>

                {result && result.totalPages > 1 && (
                    <div
                        style={{
                            display: "flex",
                            justifyContent: "space-between",
                            marginTop: 12,
                        }}
                    >
                        <button
                            className="btn sec"
                            type="button"
                            disabled={
                                busy || result.page === 0
                            }
                            onClick={() => {
                                setSelectedId("")
                                setPage(Math.max(0, page - 1))
                            }}
                        >
                            Anterior
                        </button>

                        <small>
                            Página {result.page + 1} de{" "}
                            {result.totalPages}
                        </small>

                        <button
                            className="btn sec"
                            type="button"
                            disabled={
                                busy ||
                                result.page + 1 >=
                                    result.totalPages
                            }
                            onClick={() => {
                                setSelectedId("")
                                setPage(page + 1)
                            }}
                        >
                            Próxima
                        </button>
                    </div>
                )}
            </section>

            {selected && (
                <section className="mbox">
                    <h2>
                        {selected.code} — {selected.name}
                    </h2>
                    <p className="help">
                        Versão atual: {selected.version}. O código
                        não é alterado nesta tela porque define a
                        posição hierárquica.
                    </p>

                    {canManage ? (
                        <>
                            <ResultCenterEditor
                                key={`${selected.id}:${selected.version}`}
                                center={selected}
                                busy={busy}
                                onSave={(input) =>
                                    save(selected, input)
                                }
                            />
                            <div style={{ marginTop: 8 }}>
                                <button
                                    type="button"
                                    className="btn sec sm"
                                    disabled={busy}
                                    onClick={() => setConfirming("delete")}
                                >
                                    Excluir centro
                                </button>
                            </div>
                        </>
                    ) : (
                        <p>
                            Seu acesso é somente de consulta.
                        </p>
                    )}
                </section>
            )}

            {confirming === "delete" && selected ? (
                <ConfirmDialog
                    title={`Excluir o centro ${selected.code} — ${selected.name}?`}
                    message="Se o centro já tiver lançamentos, ele é desativado em vez de excluído e continua no histórico. Centros com subcentros não podem ser excluídos."
                    confirmLabel="Excluir centro"
                    busy={mutationBusy}
                    onConfirm={() =>
                        runAndRefresh(async () => centerDeletionMessage((await deleteResultCenter(companyId, selected)).action))
                    }
                    onCancel={() => setConfirming(null)}
                />
            ) : null}

            {importOpen ? (
                <ResultCenterImportDialog
                    companyId={companyId}
                    onClose={() => setImportOpen(false)}
                    onSuccess={setMessage}
                />
            ) : null}

            {confirming === "plan" ? (
                <ConfirmDialog
                    title="Aplicar o plano sugerido de centros de resultado?"
                    message="Cria o plano inicial sugerido pelo FINEMP nesta empresa. Depois é possível renomear, desativar ou excluir os centros."
                    confirmLabel="Aplicar plano"
                    busy={mutationBusy}
                    onConfirm={() =>
                        runAndRefresh(async () => {
                            const created = await createSuggestedResultCenterPlan(companyId)
                            return `Plano sugerido aplicado: ${created.length} centros criados.`
                        })
                    }
                    onCancel={() => setConfirming(null)}
                />
            ) : null}
        </div>
    )
}

export function ResultCentersPage() {
    const {
        selectedCompany,
        hasPermission,
    } = useCompanyAccess()

    if (!selectedCompany) {
        return (
            <div className="mbox">
                Selecione uma empresa para administrar centros
                de resultado.
            </div>
        )
    }

    return (
        <ResultCentersForCompany
            key={selectedCompany.id}
            companyId={selectedCompany.id}
            canManage={hasPermission(
                "RESULT_CENTER_MANAGE",
            )}
        />
    )
}
