import { useEffect, useMemo, useState } from "react"
import { ConfirmDialog } from "../../../components/finemp/confirm-dialog"
import { ConnectorPresenceCard } from "./connector-presence-card"
import { ConnectorSyncControl } from "./connector-sync-control"
import { ApiError } from "../../../lib/api/api-client"
import {
    connectorCredentialBadgeClass,
    connectorCredentialState,
    connectorCredentialStatus,
} from "../lib/connector-credential-status"
import {
    accountingSourceConnectionLabel,
    accountingSourceTypeLabel,
    questorAccountingSources,
} from "../lib/accounting-source-labels"
import {
    createAccountingSource,
    issueConnectorCredential,
    listAccountingSources,
    listConnectorCredentials,
    revokeConnectorCredential,
    rotateConnectorCredential,
    updateAccountingSourceExternalReference,
    type AccountingSource,
    type ConnectorCredential,
} from "../api/platform-admin-api"

function describeConnectorError(error: unknown) {
    if (error instanceof ApiError) {
        if (error.status === 403) {
            return "Seu acesso precisa de CONNECTOR_MANAGE no escritório e QUESTOR_SYNC na empresa."
        }
        if (error.status === 409) {
            return "A fonte já possui credencial ativa ou existe sincronização em andamento."
        }
        if (error.status === 404) {
            return "A fonte contábil ou credencial não está mais disponível."
        }
        if (error.status === 400) {
            return "Confira os dados informados."
        }
    }

    return "Não foi possível concluir a operação do FINEMP Connector."
}

function SetupStep({
    number,
    title,
    done,
    note,
}: {
    number: number
    title: string
    done: boolean
    note: string
}) {
    return (
        <div className="card">
            <div className="lb">Etapa {number}</div>
            <div className="vl" style={{ fontSize: 16 }}>{title}</div>
            <div className="sub" style={{ marginTop: 6 }}>
                <span className={done ? "badge b-ok" : "badge b-neu"}>
                    {done ? "Pronto" : "Pendente"}
                </span>{" "}
                {note}
            </div>
        </div>
    )
}

export function ConnectorAdministrationSection({
    accountingFirmId,
    clientId,
    companyId,
    disabled = false,
}: {
    accountingFirmId: string
    clientId: string
    companyId: string
    disabled?: boolean
}) {
    const [sources, setSources] = useState<AccountingSource[]>([])
    const [credentials, setCredentials] = useState<ConnectorCredential[]>([])
    const [selectedSourceId, setSelectedSourceId] = useState("")
    const [externalReference, setExternalReference] = useState("")
    const [selectedExternalReference, setSelectedExternalReference] = useState("")
    const [credentialLabel, setCredentialLabel] = useState("Connector Questor")
    const [oneTimeSecret, setOneTimeSecret] = useState<string | null>(null)
    const [oneTimeSecretPurpose, setOneTimeSecretPurpose] =
        useState<"ISSUED" | "ROTATED" | null>(null)
    const [message, setMessage] = useState<string | null>(null)
    const [error, setError] = useState<string | null>(null)
    const [busy, setBusy] = useState(false)
    const [credentialToRevoke, setCredentialToRevoke] = useState<ConnectorCredential | null>(null)

    const selectedSource = sources.find((source) => source.id === selectedSourceId)
    const sourceCredentials = useMemo(
        () => credentials.filter(
            (credential) => credential.accountingSourceId === selectedSourceId,
        ),
        [credentials, selectedSourceId],
    )
    const activeCredential = sourceCredentials.find(
        (credential) => connectorCredentialState(credential) === "ACTIVE",
    )
    const expiredCredential = sourceCredentials.find(
        (credential) => connectorCredentialState(credential) === "EXPIRED",
    )
    const hasQuestorCode = Boolean(selectedSource?.externalReference?.trim())

    async function refreshSources() {
        const page = await listAccountingSources(
            accountingFirmId,
            clientId,
            companyId,
        )
        const questorSources = questorAccountingSources(page.items)
        const nextSelectedSourceId = questorSources.some(
            (source) => source.id === selectedSourceId,
        )
            ? selectedSourceId
            : (questorSources[0]?.id ?? "")

        setSources(questorSources)
        setSelectedSourceId(nextSelectedSourceId)
        setSelectedExternalReference(
            questorSources.find((source) => source.id === nextSelectedSourceId)
                ?.externalReference ?? "",
        )
    }

    async function refreshCredentials() {
        const page = await listConnectorCredentials(accountingFirmId)
        setCredentials(page.items)
    }

    useEffect(() => {
        let active = true

        if (!accountingFirmId || !clientId || !companyId) return

        void Promise.all([
            listAccountingSources(accountingFirmId, clientId, companyId),
            listConnectorCredentials(accountingFirmId),
        ])
            .then(([sourcePage, credentialPage]) => {
                if (!active) return

                const questorSources = questorAccountingSources(sourcePage.items)
                const firstSource = questorSources[0]

                setSources(questorSources)
                setCredentials(credentialPage.items)
                setSelectedSourceId(firstSource?.id ?? "")
                setSelectedExternalReference(
                    firstSource?.externalReference ?? "",
                )
            })
            .catch((caught) => {
                if (active) {
                    setError(describeConnectorError(caught))
                }
            })

        return () => {
            active = false
        }
    }, [accountingFirmId, clientId, companyId])

    async function copySelectedSourceId() {
        if (!selectedSource) return
        setError(null)
        try {
            await navigator.clipboard.writeText(selectedSource.id)
            setMessage("ID da fonte copiado. Use este identificador no FINEMP Connector Manager.")
        } catch {
            setError("Não foi possível copiar o ID da fonte. Selecione o identificador abaixo e copie manualmente.")
        }
    }

    async function copyOneTimeSecret() {
        if (!oneTimeSecret) return
        setError(null)
        try {
            await navigator.clipboard.writeText(oneTimeSecret)
            setMessage(
                oneTimeSecretPurpose === "ROTATED"
                    ? "Segredo copiado. No Connector Manager, use Atualizar credencial."
                    : "Segredo copiado. No Connector Manager, use Adicionar empresa quando esta fonte ainda não estiver configurada.",
            )
        } catch {
            setError("Não foi possível copiar automaticamente. Selecione o segredo e copie manualmente.")
        }
    }

    async function run(action: () => Promise<void>) {
        setBusy(true)
        setOneTimeSecret(null)
        setOneTimeSecretPurpose(null)
        setMessage(null)
        setError(null)

        try {
            await action()
        } catch (caught) {
            setError(describeConnectorError(caught))
        } finally {
            setBusy(false)
        }
    }

    return (
        <section className="mbox">
            <h2>5. Conectar esta empresa ao Questor</h2>

            <p className="help">
                Configure o vínculo desta empresa com o Questor e autorize o FINEMP Connector já instalado
                no escritório. Usuário, senha, caminho FDB e conexão Firebird continuam somente na máquina local.
            </p>

            <div className="cards" style={{ marginTop: 12 }}>
                <SetupStep
                    number={1}
                    title="Fonte Questor"
                    done={Boolean(selectedSource)}
                    note={selectedSource ? "Fonte selecionada." : "Crie ou selecione a fonte desta empresa."}
                />
                <SetupStep
                    number={2}
                    title="Código no Questor"
                    done={hasQuestorCode}
                    note={hasQuestorCode ? "CODIGOEMPRESA informado." : "Informe o CODIGOEMPRESA."}
                />
                <SetupStep
                    number={3}
                    title="Credencial do Connector"
                    done={Boolean(activeCredential)}
                    note={
                        activeCredential
                            ? "Credencial ativa."
                            : expiredCredential
                                ? "Credencial expirada. Rotacione para renovar o acesso."
                                : "Emita a credencial desta fonte."
                    }
                />
            </div>

            <div className="alert i" style={{ marginTop: 12 }}>
                <b>Nova empresa no mesmo escritório?</b>{" "}
                Não instale outro Connector. Crie a fonte desta empresa, emita a credencial e adicione
                um novo perfil à instalação existente.
            </div>

            {message ? <div className="alert i">{message}</div> : null}
            {error ? <div className="alert e">{error}</div> : null}

            {oneTimeSecret ? (
                <div className="alert w">
                    <b>Segredo do FINEMP Connector — exibido uma única vez.</b>
                    <p className="help">
                        Este segredo autentica o Connector no FINEMP. Ele não é usuário ou senha do Questor/Firebird.
                        {oneTimeSecretPurpose === "ROTATED"
                            ? " Copie agora e, no Connector Manager, use Atualizar credencial para esta fonte."
                            : " Copie agora e, se esta fonte ainda não estiver configurada, use Adicionar empresa no Connector Manager."}
                    </p>
                    <div className="fl">
                        <label htmlFor="connector-secret">Segredo do Connector</label>
                        <input
                            id="connector-secret"
                            value={oneTimeSecret}
                            readOnly
                            autoComplete="off"
                            spellCheck={false}
                            onFocus={(event) => event.currentTarget.select()}
                        />
                    </div>
                    <div style={{ display: "flex", gap: 8, flexWrap: "wrap" }}>
                        <button
                            type="button"
                            className="btn"
                            onClick={() => void copyOneTimeSecret()}
                        >
                            Copiar segredo
                        </button>
                        <button
                            type="button"
                            className="btn sec"
                            onClick={() => {
                                setOneTimeSecret(null)
                                setOneTimeSecretPurpose(null)
                            }}
                        >
                            Ocultar segredo
                        </button>
                    </div>
                </div>
            ) : null}

            <div className="panel" style={{ marginTop: 14, padding: 14 }}>
                <h3 style={{ marginTop: 0 }}>1. Fonte Questor</h3>
                <p className="help">
                    A fonte identifica de onde os dados contábeis desta empresa vêm. Ela não guarda
                    credenciais do Firebird.
                </p>

                <div className="fl">
                    <label htmlFor="accounting-source-select">Fonte desta empresa</label>
                    <select
                        id="accounting-source-select"
                        value={selectedSourceId}
                        disabled={disabled || busy}
                        onChange={(event) => {
                            setOneTimeSecret(null)
                            setOneTimeSecretPurpose(null)
                            setMessage(null)
                            setError(null)
                            const nextSourceId = event.target.value
                            setSelectedSourceId(nextSourceId)
                            setSelectedExternalReference(
                                sources.find((source) => source.id === nextSourceId)
                                    ?.externalReference ?? "",
                            )
                        }}
                    >
                        <option value="">Selecione</option>
                        {sources.map((source) => (
                            <option key={source.id} value={source.id}>
                                {accountingSourceTypeLabel(source.type)} · {source.externalReference || "sem código Questor"} · {accountingSourceConnectionLabel(source.connectionMode)}
                            </option>
                        ))}
                    </select>
                </div>

                <div className="fl">
                    <label htmlFor="accounting-source-reference">
                        Código da empresa no Questor (nova fonte)
                    </label>
                    <input
                        id="accounting-source-reference"
                        maxLength={255}
                        inputMode="numeric"
                        value={externalReference}
                        disabled={disabled || busy}
                        onChange={(event) => setExternalReference(event.target.value)}
                        placeholder="Ex.: 57"
                    />
                    <div className="help">
                        É o CODIGOEMPRESA usado para localizar esta empresa no Questor. Não é CNPJ nem senha.
                        Você também pode criar a fonte e preencher o código depois.
                    </div>
                </div>

                <button
                    type="button"
                    className="btn"
                    disabled={disabled || busy}
                    onClick={() => void run(async () => {
                        const created = await createAccountingSource(
                            accountingFirmId,
                            clientId,
                            companyId,
                            externalReference,
                        )
                        await refreshSources()
                        setSelectedSourceId(created.id)
                        setSelectedExternalReference(created.externalReference ?? "")
                        setExternalReference("")
                        setMessage("Fonte Questor criada. Confira o código da empresa antes de emitir a credencial.")
                    })}
                >
                    Criar fonte Questor
                </button>
            </div>

            {selectedSource ? (
                <>
                    <div className="panel" style={{ marginTop: 14, padding: 14 }}>
                        <h3 style={{ marginTop: 0 }}>2. Código da empresa no Questor</h3>
                        <p className="help">
                            O Connector usa este código para validar que está lendo exatamente a empresa esperada
                            dentro da base Questor.
                        </p>

                        <div className="cards">
                            <div className="card">
                                <div className="lb">Fonte</div>
                                <div className="vl" style={{ fontSize: 18 }}>
                                    {accountingSourceTypeLabel(selectedSource.type)}
                                </div>
                                <div className="sub">
                                    {selectedSource.active ? "Ativa" : "Inativa"}
                                </div>
                            </div>
                            <div className="card">
                                <div className="lb">Forma de conexão</div>
                                <div className="vl" style={{ fontSize: 18 }}>
                                    {accountingSourceConnectionLabel(selectedSource.connectionMode)}
                                </div>
                                <div className="sub">
                                    {selectedSource.connectionMode === "CONNECTOR"
                                        ? "Fonte reservada ao FINEMP Connector"
                                        : "A credencial ainda não foi emitida"}
                                </div>
                            </div>
                        </div>

                        <div className="fl full">
                            <label>ID da fonte FINEMP</label>
                            <div
                                className="panel"
                                style={{
                                    display: "flex",
                                    gap: 10,
                                    alignItems: "center",
                                    justifyContent: "space-between",
                                    padding: 10,
                                }}
                            >
                                <code style={{ overflowWrap: "anywhere" }}>
                                    {selectedSource.id}
                                </code>
                                <button
                                    type="button"
                                    className="btn sec sm"
                                    disabled={disabled || busy}
                                    onClick={() => void copySelectedSourceId()}
                                >
                                    Copiar ID da fonte
                                </button>
                            </div>
                            <div className="help">
                                Este é o identificador solicitado pelo FINEMP Connector Manager ao adicionar esta empresa.
                            </div>
                        </div>

                        <div className="fl">
                            <label htmlFor="selected-accounting-source-reference">
                                Código da empresa no Questor
                            </label>
                            <input
                                id="selected-accounting-source-reference"
                                maxLength={255}
                                inputMode="numeric"
                                value={selectedExternalReference}
                                disabled={disabled || busy}
                                onChange={(event) => setSelectedExternalReference(event.target.value)}
                                placeholder="Ex.: 57"
                            />
                            <div className="help">
                                Deve corresponder ao CODIGOEMPRESA. Não é CNPJ, nome da empresa nem credencial.
                            </div>
                        </div>

                        <button
                            type="button"
                            className="btn sec"
                            disabled={
                                disabled ||
                                busy ||
                                !selectedExternalReference.trim() ||
                                selectedExternalReference.trim() ===
                                    (selectedSource.externalReference ?? "")
                            }
                            onClick={() => void run(async () => {
                                const updated =
                                    await updateAccountingSourceExternalReference(
                                        accountingFirmId,
                                        clientId,
                                        companyId,
                                        selectedSource.id,
                                        selectedExternalReference,
                                    )
                                await refreshSources()
                                setSelectedSourceId(updated.id)
                                setSelectedExternalReference(
                                    updated.externalReference ?? "",
                                )
                                setMessage("Código da empresa no Questor atualizado.")
                            })}
                        >
                            Salvar código Questor
                        </button>
                    </div>

                    <div className="panel" style={{ marginTop: 14, padding: 14 }}>
                        <h3 style={{ marginTop: 0 }}>3. Credencial do Connector</h3>
                        <p className="help">
                            A credencial autoriza o perfil local desta fonte a conversar com o FINEMP.
                            Ela não concede acesso ao banco Questor.
                        </p>

                        <div className="fl">
                            <label htmlFor="connector-label">Identificação da credencial</label>
                            <input
                                id="connector-label"
                                maxLength={80}
                                value={credentialLabel}
                                disabled={disabled || busy}
                                onChange={(event) => setCredentialLabel(event.target.value)}
                            />
                        </div>

                        <button
                            type="button"
                            className="btn"
                            disabled={
                                disabled ||
                                busy ||
                                !hasQuestorCode ||
                                !credentialLabel.trim() ||
                                sourceCredentials.some((credential) => !credential.revokedAt)
                            }
                            title={!hasQuestorCode ? "Informe o código da empresa no Questor antes." : undefined}
                            onClick={() => void run(async () => {
                                const issued = await issueConnectorCredential(
                                    accountingFirmId,
                                    selectedSource.id,
                                    credentialLabel,
                                )
                                setOneTimeSecret(issued.secret)
                                setOneTimeSecretPurpose("ISSUED")
                                await Promise.all([
                                    refreshSources(),
                                    refreshCredentials(),
                                ])
                                setMessage(
                                    "Credencial emitida. Copie o segredo e use Adicionar empresa no Connector Manager se esta fonte ainda não estiver configurada.",
                                )
                            })}
                        >
                            Emitir credencial do Connector
                        </button>

                        {expiredCredential ? (
                            <div className="alert w" style={{ marginTop: 12 }}>
                                <b>A credencial desta fonte expirou.</b>{" "}
                                Use <b>Rotacionar</b> abaixo para gerar um novo segredo e renovar a validade.
                                O perfil local deverá receber o novo segredo.
                            </div>
                        ) : null}

                        <div className="tblwrap" style={{ marginTop: 12 }}>
                            <table>
                                <thead>
                                    <tr>
                                        <th>Identificação</th>
                                        <th>Situação</th>
                                        <th>Validade</th>
                                        <th>Ações</th>
                                    </tr>
                                </thead>
                                <tbody>
                                    {sourceCredentials.map((credential) => (
                                        <tr key={credential.id}>
                                            <td>{credential.label}</td>
                                            <td>
                                                <span
                                                    className={connectorCredentialBadgeClass(credential)}
                                                >
                                                    {connectorCredentialStatus(credential)}
                                                </span>
                                            </td>
                                            <td>
                                                {new Date(credential.expiresAt)
                                                    .toLocaleString("pt-BR")}
                                            </td>
                                            <td>
                                                {!credential.revokedAt ? (
                                                    <div style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
                                                        <button
                                                            type="button"
                                                            className="btn sec sm"
                                                            disabled={disabled || busy}
                                                            onClick={() => void run(async () => {
                                                                const rotated =
                                                                    await rotateConnectorCredential(
                                                                        accountingFirmId,
                                                                        credential.id,
                                                                    )
                                                                setOneTimeSecret(rotated.secret)
                                                                setOneTimeSecretPurpose("ROTATED")
                                                                await refreshCredentials()
                                                                setMessage(
                                                                    "Credencial rotacionada. Copie o segredo e use Atualizar credencial no Connector Manager.",
                                                                )
                                                            })}
                                                        >
                                                            Rotacionar
                                                        </button>
                                                        <button
                                                            type="button"
                                                            className="btn sec sm"
                                                            disabled={disabled || busy}
                                                            onClick={() => setCredentialToRevoke(credential)}
                                                        >
                                                            Revogar
                                                        </button>
                                                    </div>
                                                ) : (
                                                    "—"
                                                )}
                                            </td>
                                        </tr>
                                    ))}
                                </tbody>
                            </table>
                        </div>

                        {sourceCredentials.length === 0 ? (
                            <div className="empty">
                                Nenhuma credencial emitida para esta fonte.
                            </div>
                        ) : null}
                    </div>

                    {selectedSource.connectionMode === "CONNECTOR" ? (
                        <div className="panel" style={{ marginTop: 14, padding: 14 }}>
                            <h3 style={{ marginTop: 0 }}>4. Configurar perfil e sincronizar</h3>
                            <p className="help">
                                Depois de copiar o segredo, configure esta fonte no Connector Manager:
                                use Adicionar empresa para uma fonte nova ou Atualizar credencial após uma rotação.
                                Em seguida solicite a sincronização abaixo.
                            </p>
                            <ConnectorPresenceCard
                                key={`presence-${selectedSource.id}`}
                                accountingFirmId={accountingFirmId}
                                accountingSourceId={selectedSource.id}
                            />
                            <ConnectorSyncControl
                                key={selectedSource.id}
                                source={selectedSource}
                                disabled={disabled || busy}
                            />
                        </div>
                    ) : null}
                </>
            ) : (
                <div className="empty">
                    Crie ou selecione uma fonte Questor para continuar a configuração.
                </div>
            )}

            {credentialToRevoke ? (
                <ConfirmDialog
                    title="Revogar credencial do Connector?"
                    message="O perfil local desta fonte deixará de autenticar com este segredo. As outras empresas e credenciais não são alteradas."
                    confirmLabel="Revogar credencial"
                    busy={busy}
                    onCancel={() => setCredentialToRevoke(null)}
                    onConfirm={() => {
                        const credential = credentialToRevoke
                        setCredentialToRevoke(null)
                        void run(async () => {
                            await revokeConnectorCredential(
                                accountingFirmId,
                                credential.id,
                            )
                            await refreshCredentials()
                            setMessage("Credencial revogada.")
                        })
                    }}
                />
            ) : null}
        </section>
    )
}
