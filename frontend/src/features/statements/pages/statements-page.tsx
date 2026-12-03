import { useState } from "react"
import {
    useMutation,
    useQueryClient,
} from "@tanstack/react-query"
import { FileUploadField } from "../../../components/finemp/file-upload-field"
import { useToast } from "../../../components/finemp/toast-context"
import { apiErrorStatus } from "../../../lib/api/api-errors"
import { currentUserQueryKey } from "../../auth/hooks/use-current-user"
import { previewStatement } from "../api/statements-api"
import { StatementImportDialog } from "../components/statement-import-dialog"
import {
    csvSeparators,
    STATEMENT_FILE_ACCEPT,
    statementFormatOf,
} from "../lib/statement-file"
import { Panel } from "../../../components/finemp/panel"
import { Pager } from "../../../components/finemp/pager"
import { QueryError } from "../../../components/finemp/query-error"
import { useCompanyPage } from "../../../lib/api/use-company-page"
import { useCompanyAccess } from "../../companies/company-access-context"
import { useFinancialEntryCatalogs } from "../../financial-entries/hooks/use-financial-entry-catalogs"
import {
    useStatementItemCounts,
    useStatementItems,
} from "../hooks/use-statement-items"
import { StatementItemsTable } from "../components/statement-items-table"
import { StatementCreateEntryDialog } from "../components/statement-create-entry-dialog"
import {
    emptyStatementPeriod,
    statementEmptyMessage,
    statementPeriodError,
    type StatementPeriod,
} from "../lib/statement-period"
import type {
    CsvSeparator,
    StatementItem,
    StatementItemStatus,
    StatementPreviewSession,
} from "../types/statement.types"

/** Máximo do endpoint: o protótipo mostra todos os movimentos da conta. */
const PAGE_SIZE = 100

const statusPills: {
    status: StatementItemStatus | undefined
    label: string
    countKey: "PENDING" | "RECONCILED" | "IGNORED" | "ALL"
}[] = [
        { status: "PENDING", label: "Pendentes", countKey: "PENDING" },
        { status: "RECONCILED", label: "Conciliados", countKey: "RECONCILED" },
        { status: "IGNORED", label: "Ignorados", countKey: "IGNORED" },
        { status: undefined, label: "Todos", countKey: "ALL" },
    ]

const errorMessages = {
    403: "Você não tem acesso aos extratos desta empresa.",
    404: "A consulta de extratos não está disponível neste ambiente.",
}

function describePreviewError(error: unknown) {
    switch (apiErrorStatus(error)) {
        case 400:
            return "Não foi possível ler o arquivo. Confira o formato e, no CSV, o separador."
        case 403:
            return "Você não tem permissão para importar extratos nesta empresa."
        case 404:
            return "A análise de extratos não está disponível neste ambiente."
        case 413:
            return "O arquivo excede o limite de tamanho da análise."
        case 415:
            return "Tipo de arquivo ou codificação não suportados."
        case 429:
            return "Outra análise de arquivo está em andamento. Tente de novo em instantes."
        default:
            return "Não foi possível analisar o arquivo."
    }
}

/** Fluxo de caixa › Extratos e conciliação (ext do protótipo homologado). */
function StatementsCompanyPage() {
    const {
        selectedCompany,
        hasPermission,
    } = useCompanyAccess()

    const companyId = selectedCompany?.id

    // Prévia e importação exigem FINANCIAL_ENTRY_MANAGE ALL (só UX aqui).
    const canImport = hasPermission("FINANCIAL_ENTRY_MANAGE")

    const queryClient = useQueryClient()
    const showToast = useToast()

    const [separator, setSeparator] =
        useState<CsvSeparator>("SEMICOLON")
    const [statementFile, setStatementFile] =
        useState<File | null>(null)

    const [previewSession, setPreviewSession] =
        useState<StatementPreviewSession | null>(null)

    const [createItem, setCreateItem] =
        useState<StatementItem | null>(null)

    const preview = useMutation({
        mutationFn: ({
            companyId: requestCompanyId,
            file,
            bankId,
            separator: requestSeparator,
        }: {
            companyId: string
            file: File
            bankId: string
            separator: CsvSeparator
        }) => {
            const format = statementFormatOf(file.name)!

            return previewStatement(
                requestCompanyId,
                bankId,
                file,
                format,
                requestSeparator,
            )
        },
        onSuccess: setPreviewSession,
        onError: (error) => {
            setStatementFile(null)
            if (apiErrorStatus(error) === 401) {
                queryClient.setQueryData(currentUserQueryKey, null)
                return
            }

            showToast(describePreviewError(error), true)
        },
    })

    function handleFile(file: File | null) {
        setStatementFile(file)
        if (!file) {
            return
        }
        if (!bankId) {
            setStatementFile(null)
            return
        }

        if (!statementFormatOf(file.name)) {
            // PA2: o protótipo aceitava Excel; a API aceita OFX e CSV.
            setStatementFile(null)
            showToast("Use arquivo OFX ou CSV. Planilhas Excel ainda não são aceitas.", true)
            return
        }

        preview.mutate({
            companyId: companyId!,
            file,
            bankId,
            separator,
        })
    }

    const {
        bankAccounts: accounts,
        categories,
        resultCenters,
    } = useFinancialEntryCatalogs(companyId)

    const [selection, setSelection] = useState<{
        companyId: string | undefined
        bankId: string
    } | null>(null)

    const accountItems = accounts.data ?? []

    // Como no protótipo: começa pela primeira conta ativa da empresa.
    const bankId =
        selection?.companyId === companyId &&
            accountItems.some((account) => account.id === selection?.bankId)
            ? selection?.bankId
            : (accountItems.find((account) => account.active) ?? accountItems[0])?.id

    const [status, setStatus] =
        useState<StatementItemStatus | undefined>("PENDING")

    // Período (#603): from/to já aceitos pelo backend; vale para a lista e as contagens.
    const [periodInput, setPeriodInput] = useState<StatementPeriod>(emptyStatementPeriod)
    const periodError = statementPeriodError(periodInput.from, periodInput.to)
    const period = periodError ? emptyStatementPeriod : periodInput

    const [page, setPage] =
        useCompanyPage(companyId, `${bankId}:${status ?? ""}:${period.from}:${period.to}`)

    const items =
        useStatementItems(companyId, bankId, { status, ...period }, { page, size: PAGE_SIZE })

    const counts =
        useStatementItemCounts(companyId, bankId, period)

    // Conciliar/ignorar tira o item de "Pendentes"; voltar para pendente tira de "Ignorados" (#670)
    // e desconciliar tira de "Conciliados" (#698).
    function handleStatementResolved() {
        if (
            (status === "PENDING" || status === "IGNORED" || status === "RECONCILED") &&
            page > 0 &&
            items.data?.items.length === 1
        ) {
            setPage(page - 1)
        }
    }

    return (
        <>
            <Panel
                tutorialId="statement-import"
                title="Importar extrato bancário"
                help={
                    <>
                        Aceita arquivo <b>OFX</b> (baixado no internet
                        banking, opção "Money/OFX") e planilhas <b>CSV</b> com
                        colunas de data, histórico e valor. Antes de gravar,
                        o sistema mostra uma prévia para conferência. Depois
                        de importar, cada movimento pendente pode ser
                        conciliado, virar um novo lançamento ou ser ignorado.
                    </>
                }
            >
                {accounts.isError ? (
                    <QueryError
                        error={accounts.error}
                        messages={{
                            403: "Para escolher a conta do extrato é preciso acesso às contas bancárias desta empresa.",
                            404: "O cadastro de contas bancárias não está disponível neste ambiente.",
                        }}
                        fallback="Não foi possível carregar as contas bancárias."
                        onRetry={() => accounts.refetch()}
                    />
                ) : (
                    <>
                        <div className="tools">
                            <div className="f">
                                <label htmlFor="exConta">Conta do extrato</label>
                                <select
                                    id="exConta"
                                    value={bankId ?? ""}
                                    disabled={!accountItems.length}
                                    onChange={(event) => {
                                        setStatementFile(null)
                                        setSelection({
                                            companyId,
                                            bankId: event.target.value,
                                        })
                                    }}
                                >
                                    {!accountItems.length && (
                                        <option value="">
                                            {accounts.isPending ? "Carregando…" : "Nenhuma conta cadastrada"}
                                        </option>
                                    )}

                                    {accountItems.map((account) => (
                                        <option
                                            key={account.id}
                                            value={account.id}
                                        >
                                            {account.name}
                                            {account.active ? "" : " (inativa)"}
                                        </option>
                                    ))}
                                </select>
                            </div>

                            {canImport && (
                                <div className="f">
                                    <label htmlFor="exSep">Separador (CSV)</label>
                                    <select
                                        id="exSep"
                                        value={separator}
                                        disabled={preview.isPending}
                                        onChange={(event) => {
                                            setStatementFile(null)
                                            setSeparator(event.target.value as CsvSeparator)
                                        }}
                                    >
                                        {csvSeparators.map((option) => (
                                            <option
                                                key={option.value}
                                                value={option.value}
                                            >
                                                {option.label}
                                            </option>
                                        ))}
                                    </select>
                                </div>
                            )}
                        </div>

                        {canImport && (
                            <div style={{ marginTop: 14 }}>
                                <FileUploadField
                                    id="statementFile"
                                    label="Arquivo do extrato"
                                    help="OFX ou CSV · escolha a conta e, para CSV, confira o separador antes de enviar"
                                    accept={STATEMENT_FILE_ACCEPT}
                                    file={statementFile}
                                    disabled={!bankId || preview.isPending}
                                    onFileChange={handleFile}
                                />
                                {preview.isPending && (
                                    <div className="empty" role="status" style={{ marginTop: 10 }}>
                                        Analisando o arquivo antes de importar…
                                    </div>
                                )}
                            </div>
                        )}
                    </>
                )}
            </Panel>

            {bankId && (
                <>
                    <div className="tools">
                        <div className="tabs" data-tutorial-id="statement-status">
                            {statusPills.map((pill) => {
                                const count = counts[pill.countKey]

                                return (
                                    <button
                                        key={pill.label}
                                        type="button"
                                        className={pill.status === status ? "pill on" : "pill"}
                                        onClick={() => setStatus(pill.status)}
                                    >
                                        {pill.label}
                                        {count === undefined ? "" : ` (${count})`}
                                    </button>
                                )
                            })}
                        </div>

                        <label className="mut">
                            De{" "}
                            <input
                                type="date"
                                value={periodInput.from}
                                onChange={(event) => setPeriodInput((current) => ({ ...current, from: event.target.value }))}
                            />
                        </label>
                        <label className="mut">
                            Até{" "}
                            <input
                                type="date"
                                value={periodInput.to}
                                onChange={(event) => setPeriodInput((current) => ({ ...current, to: event.target.value }))}
                            />
                        </label>
                        {periodInput.from || periodInput.to ? (
                            <button type="button" className="btn sec sm" onClick={() => setPeriodInput(emptyStatementPeriod)}>
                                Limpar período
                            </button>
                        ) : null}

                        <span className="sp" />

                    </div>

                    {periodError ? <div className="alert e">{periodError}</div> : null}

                    <div
                        className="panel"
                        style={{ padding: 0 }}
                    >
                        {items.isError ? (
                            <div style={{ padding: 16 }}>
                                <QueryError
                                    error={items.error}
                                    messages={errorMessages}
                                    fallback="Não foi possível carregar os movimentos do extrato."
                                    onRetry={() => items.refetch()}
                                />
                            </div>
                        ) : (
                            <>
                                <StatementItemsTable
                                    companyId={companyId}
                                    canManage={canImport}
                                    onResolved={handleStatementResolved}
                                    onCreateEntry={setCreateItem}
                                    items={items.data?.items ?? []}
                                    loading={items.isPending}
                                    dimmed={items.isPlaceholderData}
                                />

                                {items.data && items.data.items.length === 0 && (
                                    <div className="empty">
                                        {statementEmptyMessage(counts.ALL, Boolean(period.from || period.to))}
                                    </div>
                                )}

                                {items.data && items.data.totalPages > 1 && (
                                    <div style={{ padding: "0 16px 16px" }}>
                                        <Pager
                                            page={page}
                                            totalPages={items.data.totalPages}
                                            disabled={items.isFetching}
                                            onChange={setPage}
                                        />
                                    </div>
                                )}
                            </>
                        )}
                    </div>
                </>
            )}
            {createItem && companyId && (
                <StatementCreateEntryDialog
                    companyId={companyId}
                    item={createItem}
                    bankAccounts={accounts.data ?? []}
                    categories={categories.data ?? []}
                    resultCenters={resultCenters.data ?? []}
                    onCreated={handleStatementResolved}
                    onClose={() => setCreateItem(null)}
                />
            )}

            {previewSession &&
                companyId &&
                previewSession.companyId === companyId && (
                    <StatementImportDialog
                        // Nova prévia = nova seleção e novas confirmações.
                        key={previewSession.sha256 + previewSession.file.name}
                        companyId={companyId}
                        session={previewSession}
                        accountName={
                            accountItems.find(
                                (account) => account.id === previewSession.bankId,
                            )?.name ?? ""
                        }
                        canImport={canImport}
                        onClose={() => {
                            setPreviewSession(null)
                            setStatementFile(null)
                        }}
                    />
                )}
        </>
    )
}


/**
 * Remonta o estado da tela quando a empresa muda.
 * Isso descarta preview, seleção e mutations pendentes do escopo anterior.
 */
export function StatementsPage() {
    const { selectedCompany } = useCompanyAccess()

    return (
        <StatementsCompanyPage
            key={selectedCompany?.id ?? "no-company"}
        />
    )
}
