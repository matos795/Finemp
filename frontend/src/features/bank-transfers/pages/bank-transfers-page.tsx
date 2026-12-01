import { useEffect, useRef, useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { ConfirmDialog } from "../../../components/finemp/confirm-dialog"
import { Modal } from "../../../components/finemp/modal"
import { Panel } from "../../../components/finemp/panel"
import { Pager } from "../../../components/finemp/pager"
import { useToast } from "../../../components/finemp/toast-context"
import { BarActions } from "../../../components/layout/bar-actions"
import { newIdempotencyKey } from "../../../lib/api/idempotency"
import { useCompanyPage } from "../../../lib/api/use-company-page"
import { formatExactCurrency, formatIsoDate } from "../../../lib/formatters/decimal"
import { useCompanyAccess } from "../../companies/company-access-context"
import { listBankAccounts } from "../../bank-accounts/api/bank-accounts-api"
import { loadAllPages } from "../../financial-entries/api/financial-catalogs-api"
import {
    createBankTransfer,
    deleteBankTransfer,
    listBankTransfers,
    type BankTransfer,
    type BankTransferValues,
} from "../api/bank-transfers-api"
import { bankTransferErrorMessage, validateTransferForm, type TransferForm } from "../lib/bank-transfer-form"

/**
 * Fluxo de caixa › Transferências (#595): transferências entre contas da
 * própria empresa pelos contratos §16/§17. Leitura com BANK_ACCOUNT_VIEW ou
 * _MANAGE; escrita só com _MANAGE (o backend decide). Nenhum saldo é calculado
 * aqui: os relatórios de contas usam os dados do backend.
 */
export function BankTransfersPage() {
    const { selectedCompany } = useCompanyAccess()

    return <CompanyTransfers key={selectedCompany?.id ?? "no-company"} />
}

function transfersKey(companyId: string | undefined) {
    return ["bank-transfers", companyId] as const
}

function CompanyTransfers() {
    const { selectedCompany, hasPermission } = useCompanyAccess()
    const companyId = selectedCompany?.id
    const canManage = Boolean(companyId) && hasPermission("BANK_ACCOUNT_MANAGE")
    const queryClient = useQueryClient()
    const toast = useToast()
    const [page, setPage] = useCompanyPage(companyId)
    const [creating, setCreating] = useState(false)
    const [deleting, setDeleting] = useState<BankTransfer | null>(null)

    const transfers = useQuery({
        queryKey: [...transfersKey(companyId), page] as const,
        queryFn: () => listBankTransfers(companyId!, page),
        enabled: Boolean(companyId),
        placeholderData: (previous) => previous,
        retry: false,
    })

    // Depois de excluir, a página atual pode deixar de existir: volta para a última válida.
    const totalPages = transfers.data?.totalPages
    useEffect(() => {
        if (totalPages !== undefined && page > 0 && page >= totalPages) {
            setPage(Math.max(totalPages - 1, 0))
        }
    }, [totalPages, page, setPage])

    // A chave só é reaproveitada no reenvio da mesma exclusão (resposta perdida).
    const deleteKey = useRef<{ id: string; version: number; key: string } | null>(null)
    const remove = useMutation({
        mutationFn: (transfer: BankTransfer) => {
            const last = deleteKey.current
            const key =
                last && last.id === transfer.id && last.version === transfer.version ? last.key : newIdempotencyKey()
            deleteKey.current = { id: transfer.id, version: transfer.version, key }

            return deleteBankTransfer(companyId!, transfer, key)
        },
        onSuccess: () => {
            deleteKey.current = null
            toast("Transferência excluída.")
        },
        onError: (error) => toast(bankTransferErrorMessage(error, "delete"), true),
        onSettled: async () => {
            setDeleting(null)
            await refreshAfterTransfer(queryClient, companyId)
        },
    })

    const data = transfers.isError ? undefined : transfers.data
    const items = data?.items ?? []

    return (
        <>
            {canManage ? (
                <BarActions>
                    <button type="button" className="btn" onClick={() => setCreating(true)}>
                        + Transferência
                    </button>
                </BarActions>
            ) : null}

            <Panel
                title="Transferências entre contas"
                help="Movimentação de dinheiro entre contas da própria empresa (por exemplo, da conta corrente para a aplicação). Não é receita nem despesa e não entra na DRE."
            >
                {transfers.isError ? (
                    <div className="empty">
                        {bankTransferErrorMessage(transfers.error, "list")}{" "}
                        <button type="button" className="lnk" onClick={() => void transfers.refetch()}>
                            Tentar de novo
                        </button>
                    </div>
                ) : (
                    <>
                        <div
                            className="tblwrap"
                            style={transfers.isPlaceholderData ? { opacity: 0.6 } : undefined}
                        >
                            <table>
                                <thead>
                                    <tr>
                                        <th>Data</th>
                                        <th>Origem</th>
                                        <th>Destino</th>
                                        <th>Descrição</th>
                                        <th className="r">Valor</th>
                                        {canManage ? <th>Ações</th> : null}
                                    </tr>
                                </thead>
                                <tbody>
                                    {items.map((transfer) => (
                                        <tr key={transfer.id}>
                                            <td>{formatIsoDate(transfer.transferDate)}</td>
                                            <td>{transfer.originBankAccountName}</td>
                                            <td>{transfer.destinationBankAccountName}</td>
                                            <td>{transfer.description || "—"}</td>
                                            <td className="r num">{formatExactCurrency(transfer.amount)}</td>
                                            {canManage ? (
                                                <td>
                                                    <button
                                                        type="button"
                                                        className="btn sec sm"
                                                        disabled={remove.isPending}
                                                        onClick={() => setDeleting(transfer)}
                                                    >
                                                        Excluir
                                                    </button>
                                                </td>
                                            ) : null}
                                        </tr>
                                    ))}
                                </tbody>
                            </table>
                        </div>

                        {transfers.isPending ? (
                            <div className="empty">Carregando…</div>
                        ) : items.length === 0 ? (
                            <div className="empty">
                                {canManage
                                    ? "Nenhuma transferência ainda. Use + Transferência para mover valores entre contas."
                                    : "Nenhuma transferência ainda."}
                            </div>
                        ) : null}

                        <Pager
                            page={page}
                            totalPages={data?.totalPages ?? 0}
                            disabled={transfers.isFetching}
                            onChange={setPage}
                        />
                    </>
                )}
            </Panel>

            {creating && companyId ? (
                <TransferDialog
                    companyId={companyId}
                    onClose={() => setCreating(false)}
                    onSaved={async () => {
                        setCreating(false)
                        toast("Transferência registrada.")
                        await refreshAfterTransfer(queryClient, companyId)
                    }}
                />
            ) : null}

            {deleting && companyId ? (
                <ConfirmDialog
                    title="Excluir esta transferência?"
                    message={`${deleting.originBankAccountName} → ${deleting.destinationBankAccountName}, ${formatExactCurrency(deleting.amount)} em ${formatIsoDate(deleting.transferDate)}. A exclusão não pode ser desfeita.`}
                    confirmLabel="Excluir"
                    busy={remove.isPending}
                    onConfirm={() => remove.mutate(deleting)}
                    onCancel={() => setDeleting(null)}
                />
            ) : null}
        </>
    )
}

/** Transferência muda saldos por conta: recarrega a lista e os dados financeiros da empresa. */
async function refreshAfterTransfer(
    queryClient: ReturnType<typeof useQueryClient>,
    companyId: string | undefined,
) {
    await queryClient.invalidateQueries({ queryKey: transfersKey(companyId) })
    await queryClient.invalidateQueries({
        predicate: (query) => query.queryKey.includes(companyId),
    })
}

function TransferDialog({
    companyId,
    onClose,
    onSaved,
}: {
    companyId: string
    onClose: () => void
    onSaved: () => Promise<void>
}) {
    const [form, setForm] = useState<TransferForm>({
        origin: "",
        destination: "",
        date: "",
        amount: "",
        description: "",
    })
    const [error, setError] = useState("")
    // A chave só é reaproveitada se o mesmo pedido for reenviado (ex.: resposta perdida).
    const attempt = useRef<{ body: string; key: string } | null>(null)

    const accounts = useQuery({
        queryKey: ["bank-transfers", companyId, "accounts"] as const,
        // Todas as páginas: contas ativas podem estar além das 100 primeiras.
        queryFn: () => loadAllPages((page) => listBankAccounts(companyId, { page, size: 100 })),
        retry: false,
    })
    const activeAccounts = (accounts.data ?? []).filter((account) => account.active)

    const save = useMutation({
        mutationFn: (values: BankTransferValues) => {
            const body = JSON.stringify(values)
            const key = attempt.current?.body === body ? attempt.current.key : newIdempotencyKey()
            attempt.current = { body, key }

            return createBankTransfer(companyId, values, key)
        },
        onSuccess: () => onSaved(),
        onError: (caught) => setError(bankTransferErrorMessage(caught, "create")),
    })

    function submit() {
        setError("")
        const result = validateTransferForm(form)

        if (!result.ok) {
            setError(result.message)
            return
        }

        save.mutate(result.values)
    }

    const set = (field: keyof TransferForm) => (value: string) => setForm((current) => ({ ...current, [field]: value }))

    return (
        <Modal onClose={save.isPending ? undefined : onClose} labelledBy="transferDialogTitle">
            <h2 id="transferDialogTitle">Nova transferência</h2>

            {accounts.isError ? (
                <div className="alert e">Não foi possível carregar as contas bancárias.</div>
            ) : !accounts.isPending && activeAccounts.length < 2 ? (
                <div className="alert e">Para transferir, a empresa precisa de pelo menos duas contas ativas.</div>
            ) : null}

            <div className="fg">
                <div className="fl">
                    <label htmlFor="transferOrigin">De (origem)</label>
                    <select id="transferOrigin" value={form.origin} onChange={(event) => set("origin")(event.target.value)}>
                        <option value="">Escolha a conta</option>
                        {activeAccounts.map((account) => (
                            <option key={account.id} value={account.id}>
                                {account.name}
                            </option>
                        ))}
                    </select>
                </div>

                <div className="fl">
                    <label htmlFor="transferDestination">Para (destino)</label>
                    <select
                        id="transferDestination"
                        value={form.destination}
                        onChange={(event) => set("destination")(event.target.value)}
                    >
                        <option value="">Escolha a conta</option>
                        {activeAccounts.map((account) => (
                            <option key={account.id} value={account.id}>
                                {account.name}
                            </option>
                        ))}
                    </select>
                </div>

                <div className="fl">
                    <label htmlFor="transferDate">Data</label>
                    <input id="transferDate" type="date" value={form.date} onChange={(event) => set("date")(event.target.value)} />
                </div>

                <div className="fl">
                    <label htmlFor="transferAmount">Valor (R$)</label>
                    <input
                        id="transferAmount"
                        inputMode="decimal"
                        placeholder="0,00"
                        value={form.amount}
                        onChange={(event) => set("amount")(event.target.value)}
                    />
                </div>

                <div className="fl full">
                    <label htmlFor="transferDescription">Descrição (opcional)</label>
                    <input
                        id="transferDescription"
                        maxLength={255}
                        value={form.description}
                        onChange={(event) => set("description")(event.target.value)}
                    />
                </div>
            </div>

            {error ? <div className="alert e">{error}</div> : null}

            <div className="ma">
                <button className="btn sec" type="button" disabled={save.isPending} onClick={onClose}>
                    Cancelar
                </button>
                <button className="btn" type="button" disabled={save.isPending} onClick={submit}>
                    {save.isPending ? "Salvando…" : "Registrar transferência"}
                </button>
            </div>
        </Modal>
    )
}
