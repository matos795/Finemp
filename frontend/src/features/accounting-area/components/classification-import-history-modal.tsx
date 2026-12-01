import { useState } from "react"
import { useMutation, useQuery } from "@tanstack/react-query"
import { ConfirmDialog } from "../../../components/finemp/confirm-dialog"
import { Modal } from "../../../components/finemp/modal"
import { Pager } from "../../../components/finemp/pager"
import { apiErrorCode, apiErrorStatus } from "../../../lib/api/api-errors"
import {
    listClassificationImportBatches,
    revertClassificationImportBatch,
    type AccountingClassificationImportBatch,
} from "../api/classification-import-api"
import type { AccountingSourceOption } from "../hooks/use-accounting-sources"

interface ClassificationImportHistoryModalProps {
    companyId: string
    sources: AccountingSourceOption[]
    onClose: () => void
    onReverted: () => void
}

function formatDate(value: string) {
    return new Date(value).toLocaleString("pt-BR")
}

function revertError(error: unknown) {
    switch (apiErrorCode(error)) {
        case "IMPORT_REVERT_CONFLICT":
            return "Não foi possível desfazer: uma ou mais contas foram alteradas depois desta importação. Nenhuma alteração foi revertida."
        case "IMPORT_ALREADY_REVERTED":
            return "Esta importação já foi desfeita."
        case "IMPORT_BATCH_NOT_FOUND":
            return "Esta importação não está mais disponível."
    }
    if (apiErrorStatus(error) === 403) {
        return "Você não tem permissão para desfazer importações desta empresa."
    }
    return "Não foi possível desfazer a importação."
}

export function ClassificationImportHistoryModal({
    companyId,
    sources,
    onClose,
    onReverted,
}: ClassificationImportHistoryModalProps) {
    const [page, setPage] = useState(0)
    const [confirming, setConfirming] = useState<AccountingClassificationImportBatch | null>(null)
    const [error, setError] = useState("")

    const history = useQuery({
        queryKey: ["accounting-classification-import-history", companyId, page],
        queryFn: () => listClassificationImportBatches(companyId, page, 20),
        retry: false,
    })

    const revert = useMutation({
        mutationFn: (batchId: string) => revertClassificationImportBatch(companyId, batchId),
        onSuccess: async () => {
            setConfirming(null)
            setError("")
            await history.refetch()
            onReverted()
        },
        onError: (caught) => {
            setConfirming(null)
            setError(revertError(caught))
        },
    })

    const sourceNames = new Map(sources.map((source) => [source.id, source.label]))

    return (
        <>
            {!confirming ? (
            <Modal width={900} labelledBy="classificationImportHistoryTitle" onClose={revert.isPending ? undefined : onClose}>
                <div className="mh">
                    <div>
                        <h2 id="classificationImportHistoryTitle">Histórico de importações</h2>
                        <p className="help" style={{ marginBottom: 0 }}>
                            Cada lote registra somente as classificações alteradas. Desfazer restaura o estado anterior
                            apenas se nenhuma conta do lote tiver sido modificada depois.
                        </p>
                    </div>
                    <button type="button" className="btn sec sm" disabled={revert.isPending} onClick={onClose}>
                        Fechar
                    </button>
                </div>

                {error ? <div className="alert e">{error}</div> : null}

                {history.isLoading ? (
                    <div className="empty">Carregando histórico…</div>
                ) : history.isError ? (
                    <div className="empty">
                        {apiErrorStatus(history.error) === 403
                            ? "Sem permissão para consultar o histórico de importações."
                            : "Não foi possível carregar o histórico."}{" "}
                        <button type="button" className="lnk" onClick={() => void history.refetch()}>
                            Tentar de novo
                        </button>
                    </div>
                ) : history.data && history.data.items.length > 0 ? (
                    <>
                        <div className="tblwrap" style={{ marginTop: 14 }}>
                            <table>
                                <thead>
                                    <tr>
                                        <th>Aplicada em</th>
                                        <th>Fonte</th>
                                        <th>Impacto</th>
                                        <th>Situação</th>
                                        <th />
                                    </tr>
                                </thead>
                                <tbody>
                                    {history.data.items.map((batch) => (
                                        <tr key={batch.id}>
                                            <td>{formatDate(batch.appliedAt)}</td>
                                            <td>{sourceNames.get(batch.accountingSourceId) ?? "Fonte contábil"}</td>
                                            <td>
                                                {batch.classifiedCount} classificada(s)
                                                {batch.reclassifiedCount > 0
                                                    ? ` · ${batch.reclassifiedCount} reclassificada(s)`
                                                    : ""}
                                            </td>
                                            <td>
                                                {batch.status === "APPLIED" ? (
                                                    <span className="tag ok">Aplicada</span>
                                                ) : (
                                                    <span className="tag">Desfeita</span>
                                                )}
                                                {batch.revertedAt ? (
                                                    <small className="mut" style={{ display: "block", marginTop: 3 }}>
                                                        {formatDate(batch.revertedAt)}
                                                    </small>
                                                ) : null}
                                            </td>
                                            <td style={{ textAlign: "right" }}>
                                                {batch.status === "APPLIED" ? (
                                                    <button
                                                        type="button"
                                                        className="btn sec sm"
                                                        disabled={revert.isPending}
                                                        onClick={() => {
                                                            setError("")
                                                            setConfirming(batch)
                                                        }}
                                                    >
                                                        Desfazer
                                                    </button>
                                                ) : (
                                                    <span className="mut">—</span>
                                                )}
                                            </td>
                                        </tr>
                                    ))}
                                </tbody>
                            </table>
                        </div>
                        <Pager
                            page={history.data.page}
                            totalPages={history.data.totalPages}
                            disabled={history.isFetching || revert.isPending}
                            onChange={setPage}
                        />
                    </>
                ) : (
                    <div className="empty">
                        Nenhuma importação de classificação foi aplicada nesta empresa ainda.
                    </div>
                )}
            </Modal>
            ) : null}

            {confirming ? (
                <ConfirmDialog
                    title="Desfazer importação?"
                    message={`O FINEMP tentará restaurar as ${confirming.classifiedCount + confirming.reclassifiedCount} conta(s) alteradas por este lote. Se alguma delas tiver sido modificada depois, nada será desfeito.`}
                    confirmLabel="Desfazer importação"
                    busy={revert.isPending}
                    onCancel={() => setConfirming(null)}
                    onConfirm={() => revert.mutate(confirming.id)}
                />
            ) : null}
        </>
    )
}
