import {
    useCallback,
    useEffect,
    useState,
} from "react"
import { useQueryClient } from "@tanstack/react-query"
import { Pager } from "../../../components/finemp/pager"
import { QueryError } from "../../../components/finemp/query-error"
import { BarActions } from "../../../components/layout/bar-actions"
import { useCompanyPage } from "../../../lib/api/use-company-page"
import { useCompanyAccess } from "../../companies/company-access-context"
import { FinancialEntriesTable } from "../components/financial-entries-table"
import { FinancialEntryDialog } from "../components/financial-entry-dialog"
import { FinancialEntryFilters } from "../components/financial-entry-filters"
import { FinancialEntrySettlementDialog } from "../components/financial-entry-settlement-dialog"
import { FinancialEntryWithholdingsModal } from "../components/financial-entry-withholdings-modal"
import { FinancialOnboardingPanel } from "../components/financial-onboarding-panel"
import { useFinancialEntries } from "../hooks/use-financial-entries"
import { useFinancialEntryCatalogs } from "../hooks/use-financial-entry-catalogs"
import { canManageFinancialEntries } from "../lib/financial-entry-access"
import {
    REVERSAL_DONE_MESSAGE,
    canReverseFinancialEntrySettlement,
    canSettleFinancialEntry,
    reversalConfirmation,
    settlementTargetFromEntry,
} from "../lib/financial-entry-settlement"
import { useReverseFinancialEntrySettlement } from "../hooks/use-reverse-financial-entry-settlement"
import { useDeleteFinancialEntry } from "../hooks/use-delete-financial-entry"
import {
    canDeleteFinancialEntry,
    deletionConfirmation,
    deletionDoneMessage,
} from "../lib/financial-entry-deletion"
import { ConfirmDialog } from "../../../components/finemp/confirm-dialog"
import { useToast } from "../../../components/finemp/toast-context"
import { apiErrorStatus } from "../../../lib/api/api-errors"
import { currentUserQueryKey } from "../../auth/hooks/use-current-user"
import { describeFinancialEntryError } from "../lib/financial-entry-errors"
import {
    EntriesExportTooLargeError,
    ENTRIES_EXPORT_LIMIT,
    financialEntriesCsv,
    financialEntriesCsvFilename,
    loadFinancialEntriesForExport,
} from "../lib/financial-entries-export"
import { downloadCsv } from "../../../lib/export/download-csv"
import { todayIso } from "../../../lib/formatters/local-date"
import {
    financialOnboarding,
    type CatalogLoad,
} from "../lib/financial-onboarding"
import {
    emptyFinancialEntryFilter,
    type FinancialDirection,
    type FinancialEntry,
    type FinancialEntryFilter,
} from "../types/financial-entry.types"

/** A janela pertence à empresa em que foi aberta; trocar de empresa a fecha. */
type DialogState = { companyId: string } & (
    | { mode: "create", direction: FinancialDirection }
    | { mode: "edit", entry: FinancialEntry }
    | { mode: "settle", entry: FinancialEntry }
    | { mode: "reverse", entry: FinancialEntry }
    | { mode: "delete", entry: FinancialEntry }
    | { mode: "withholdings", entry: FinancialEntry }
)

const listErrorMessages = {
    400: "Confira os filtros (a data final não pode ser anterior à inicial).",
    403: "Você não tem acesso aos lançamentos desta empresa.",
    404: "Lançamentos não estão disponíveis neste ambiente.",
}

/**
 * Fluxo de caixa › Lançamentos (renderLanc do protótipo): lista, filtros,
 * "+ Entrada", "+ Saída", "Editar", "Pagar"/"Receber" (baixa) e "Desfazer
 * baixa" (estorno, com confirmação) e "Excluir" (#591, com confirmação).
 * Leitura exige FINANCIAL_ENTRY_VIEW ou _MANAGE (rota); escrita,
 * FINANCIAL_ENTRY_MANAGE. Repetição, anexos, lote e exportação ficam para
 * entregas próprias.
 */
export function FinancialEntriesPage() {
    const { selectedCompany } = useCompanyAccess()

    // O estado operacional da tela pertence à Company ativa. Remontar o
    // conteúdo evita carregar filtros ou uma janela aberta de outra Company.
    return (
        <FinancialEntriesCompanyPage
            key={selectedCompany?.id ?? "no-company"}
        />
    )
}

function FinancialEntriesCompanyPage() {
    const { selectedCompany, hasPermission } = useCompanyAccess()
    const companyId = selectedCompany?.id
    const canManage = canManageFinancialEntries(hasPermission)
    const canViewWithholdings =
        hasPermission("FINANCIAL_ENTRY_VIEW") ||
        hasPermission("FINANCIAL_ENTRY_MANAGE")

    const [filter, setFilter] = useState<FinancialEntryFilter>(emptyFinancialEntryFilter)
    const [page, setPage] = useCompanyPage(companyId, JSON.stringify(filter))
    const [dialog, setDialog] = useState<DialogState | null>(null)
    const queryClient = useQueryClient()
    const showToast = useToast()
    const [exporting, setExporting] = useState(false)

    async function exportFilter(current: FinancialEntryFilter) {
        if (!companyId) return

        setExporting(true)

        try {
            const rows = await loadFinancialEntriesForExport(companyId, current)
            downloadCsv(financialEntriesCsvFilename(current, todayIso()), financialEntriesCsv(rows))
            showToast(`${rows.length} lançamento(s) exportado(s).`)
        } catch (error) {
            showToast(
                error instanceof EntriesExportTooLargeError
                    ? `O filtro tem ${error.total} lançamentos; exporte até ${ENTRIES_EXPORT_LIMIT} por vez (refine o período).`
                    : "Não foi possível exportar os lançamentos. Tente novamente.",
                true,
            )
        } finally {
            setExporting(false)
        }
    }
    const reverse = useReverseFinancialEntrySettlement(companyId ?? "")
    const reversingId = reverse.isPending ? reverse.variables?.id ?? null : null

    const remove = useDeleteFinancialEntry(companyId ?? "")
    const deletingId = remove.isPending ? remove.variables?.id ?? null : null

    async function confirmDeletion(entry: FinancialEntry) {
        try {
            const receipt = await remove.mutateAsync(entry)
            showToast(deletionDoneMessage(receipt))
        } catch (error) {
            if (apiErrorStatus(error) === 401) {
                queryClient.setQueryData(currentUserQueryKey, null)
                return
            }

            showToast(describeFinancialEntryError(error, "delete"), true)
        } finally {
            setDialog(null)
        }
    }

    async function confirmReversal(entry: FinancialEntry) {
        try {
            await reverse.mutateAsync(entry)
            showToast(REVERSAL_DONE_MESSAGE)
        } catch (error) {
            if (apiErrorStatus(error) === 401) {
                queryClient.setQueryData(currentUserQueryKey, null)
                return
            }

            showToast(describeFinancialEntryError(error, "reverse"), true)
        } finally {
            setDialog(null)
        }
    }

    const entries = useFinancialEntries(companyId, filter, page)

    // Depois de excluir (inclusive uma série inteira), a página atual pode
    // deixar de existir: volta para a última página válida.
    const totalPages = entries.data?.totalPages
    useEffect(() => {
        if (totalPages !== undefined && page > 0 && page >= totalPages) {
            setPage(Math.max(totalPages - 1, 0))
        }
    }, [totalPages, page, setPage])
    const { bankAccounts, categories, resultCenters } = useFinancialEntryCatalogs(companyId)

    const changeFilter = useCallback(
        (next: FinancialEntryFilter) => setFilter(next),
        [],
    )

    const bankList = bankAccounts.data ?? []
    const categoryList = categories.data ?? []
    const centerList = resultCenters.data ?? []

    // Antes de lançar: conta e categoria vêm de cadastros próprios. O React
    // só orienta (tela de contas, plano padrão por clique); nada é criado ao
    // abrir a página.
    const onboarding = financialOnboarding({
        hasPermission,
        bankAccounts: toCatalogLoad(bankAccounts),
        categories: toCatalogLoad(categories),
    })

    const catalogsReady = onboarding.ready

    const data = entries.data
    const items = data?.items ?? []

    return (
        <>
            {canManage ? (
                <BarActions>
                    <button
                        type="button"
                        className="btn ent"
                        data-tutorial-id="financial-entries-new-income"
                        disabled={!catalogsReady}
                        title={catalogsReady ? undefined : "Complete os passos indicados na tela antes de lançar."}
                        onClick={() => setDialog({ companyId: companyId!, mode: "create", direction: "INCOME" })}
                    >
                        + Entrada
                    </button>
                    <button
                        type="button"
                        className="btn sai"
                        data-tutorial-id="financial-entries-new-expense"
                        disabled={!catalogsReady}
                        title={catalogsReady ? undefined : "Complete os passos indicados na tela antes de lançar."}
                        onClick={() => setDialog({ companyId: companyId!, mode: "create", direction: "EXPENSE" })}
                    >
                        + Saída
                    </button>
                </BarActions>
            ) : null}

            <FinancialEntryFilters
                filter={filter}
                onChange={changeFilter}
                bankAccounts={bankList}
                categories={categoryList}
                resultCenters={centerList}
                onExport={(current) => void exportFilter(current)}
                exporting={exporting || !companyId}
            />

            {companyId ? (
                <FinancialOnboardingPanel
                    companyId={companyId}
                    onboarding={onboarding}
                />
            ) : null}

            {entries.isError ? (
                <QueryError
                    error={entries.error}
                    messages={listErrorMessages}
                    fallback={describeFinancialEntryError(entries.error, "list")}
                    onRetry={() => entries.refetch()}
                />
            ) : (
                <>
                    <div className="tools">
                        <span className="mut">
                            {data ? `${data.totalItems} lançamento(s)` : "Carregando…"}
                        </span>
                        <span className="sp" />
                    </div>

                    <div
                        className="panel"
                        style={{ padding: 0 }}
                    >
                        <div
                            className="tblwrap"
                            data-tutorial-id="financial-entries-table"
                            style={entries.isPlaceholderData ? { opacity: 0.6 } : undefined}
                        >
                            <FinancialEntriesTable
                                entries={items}
                                canManage={canManage}
                                canEdit={canManage && catalogsReady}
                                canSettle={(entry) => canSettleFinancialEntry(entry, hasPermission)}
                                onEdit={(entry) => setDialog({ companyId: companyId!, mode: "edit", entry })}
                                onSettle={(entry) => setDialog({ companyId: companyId!, mode: "settle", entry })}
                                canReverse={(entry) => canReverseFinancialEntrySettlement(entry, hasPermission)}
                                showWithholdings={canViewWithholdings}
                                onWithholdings={(entry) =>
                                    setDialog({ companyId: companyId!, mode: "withholdings", entry })
                                }
                                reversingId={reversingId}
                                onReverse={(entry) => setDialog({ companyId: companyId!, mode: "reverse", entry })}
                                canDelete={(entry) => canDeleteFinancialEntry(entry, hasPermission)}
                                deletingId={deletingId}
                                onDelete={(entry) => setDialog({ companyId: companyId!, mode: "delete", entry })}
                            />
                        </div>

                        {entries.isPending ? (
                            <div className="empty">Carregando…</div>
                        ) : items.length === 0 ? (
                            <div className="empty">
                                {JSON.stringify(filter) === JSON.stringify(emptyFinancialEntryFilter)
                                    ? canManage
                                        ? "Nenhum lançamento ainda. Use os botões + Entrada e + Saída."
                                        : "Nenhum lançamento ainda."
                                    : "Nenhum lançamento com esses filtros."}
                            </div>
                        ) : null}

                        <Pager
                            page={page}
                            totalPages={data?.totalPages ?? 0}
                            disabled={entries.isFetching}
                            onChange={setPage}
                        />
                    </div>
                </>
            )}

            {dialog?.mode === "reverse" && companyId && dialog.companyId === companyId ? (
                <ConfirmDialog
                    {...reversalConfirmation(dialog.entry)}
                    busy={reverse.isPending}
                    onConfirm={() => confirmReversal(dialog.entry)}
                    onCancel={() => setDialog(null)}
                />
            ) : null}

            {dialog?.mode === "delete" && companyId && dialog.companyId === companyId ? (
                <ConfirmDialog
                    {...deletionConfirmation(dialog.entry)}
                    busy={remove.isPending}
                    onConfirm={() => confirmDeletion(dialog.entry)}
                    onCancel={() => setDialog(null)}
                />
            ) : null}

            {dialog?.mode === "withholdings" && companyId && dialog.companyId === companyId ? (
                <FinancialEntryWithholdingsModal
                    key={`withholdings-${dialog.entry.id}-${dialog.entry.version}`}
                    companyId={companyId}
                    entry={dialog.entry}
                    canManage={canManage}
                    onClose={() => setDialog(null)}
                />
            ) : null}

            {dialog?.mode === "settle" && companyId && dialog.companyId === companyId ? (
                <FinancialEntrySettlementDialog
                    key={`settle-${dialog.entry.id}-${dialog.entry.version}`}
                    companyId={companyId}
                    target={settlementTargetFromEntry(dialog.entry)}
                    bankAccounts={bankAccounts.isSuccess ? bankList : null}
                    onClose={() => setDialog(null)}
                />
            ) : null}

            {dialog && (dialog.mode === "create" || dialog.mode === "edit") && companyId && dialog.companyId === companyId && catalogsReady ? (
                <FinancialEntryDialog
                    key={dialog.mode === "edit" ? `edit-${dialog.entry.id}-${dialog.entry.version}` : `new-${dialog.direction}`}
                    companyId={companyId}
                    entry={dialog.mode === "edit" ? dialog.entry : undefined}
                    direction={dialog.mode === "edit" ? dialog.entry.values.direction : dialog.direction}
                    bankAccounts={bankList}
                    categories={categoryList}
                    resultCenters={resultCenters.isError ? [] : centerList}
                    onClose={() => setDialog(null)}
                />
            ) : null}
        </>
    )
}

/** Converte o estado de uma consulta de catálogo para a decisão de onboarding. */
function toCatalogLoad<T>(query: { isPending: boolean, isError: boolean, data?: T[] }): CatalogLoad<T> {
    if (query.isError) {
        return { status: "error" }
    }

    if (query.isPending || !query.data) {
        return { status: "loading" }
    }

    return { status: "ready", items: query.data }
}
