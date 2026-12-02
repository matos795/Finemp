import {
    formatExactDecimalCell,
    formatIsoDate,
    isNegativeExactDecimal,
} from "../../../lib/formatters/decimal"
import type { StatementItem } from "../types/statement.types"
import { StatementCandidatesCells } from "./statement-candidates-cell"
import { IgnoreStatementButton } from "./ignore-statement-button"
import { RestoreStatementButton } from "./restore-statement-button"
import { UnreconcileStatementButton } from "./unreconcile-statement-button"

interface StatementItemsTableProps {
    companyId: string | undefined
    /** FINANCIAL_ENTRY_MANAGE (só UX; o backend autoriza). */
    canManage: boolean
    onResolved: () => void
    onCreateEntry: (item: StatementItem) => void
    items: StatementItem[]
    loading: boolean
    dimmed: boolean
}

/**
 * Tabela de movimentos do extrato (ext do protótipo homologado).
 * Pendentes mostram sugestões do servidor e permitem conciliar, criar
 * lançamento a partir do movimento ou ignorá-lo; ignorados podem voltar a
 * pendente (#670). Desfazer conciliação não aparece: depende de decidir o
 * estorno da baixa feita na conciliação (PONTO ABERTO).
 */
export function StatementItemsTable({
    companyId,
    canManage,
    onResolved,
    onCreateEntry,
    items,
    loading,
    dimmed,
}: StatementItemsTableProps) {
    return (
        <div className="tblwrap" data-tutorial-id="statement-items">
            <table style={dimmed ? { opacity: 0.6 } : undefined}>
                <thead>
                    <tr>
                        <th>Data</th>
                        <th>Histórico do banco</th>
                        <th className="n">Valor</th>
                        <th>Lançamento no sistema</th>
                        <th>Ações</th>
                    </tr>
                </thead>

                <tbody>
                    {loading && (
                        <tr>
                            <td
                                colSpan={5}
                                className="empty"
                            >
                                Carregando…
                            </td>
                        </tr>
                    )}

                    {items.map((item) => {
                        const amount = item.values.signedAmount

                        return (
                            <tr key={item.id}>
                                <td>{formatIsoDate(item.values.postedDate)}</td>

                                <td style={{ fontSize: 13 }}>
                                    {item.values.memo}
                                    {item.values.documentReference && (
                                        <div
                                            className="mut"
                                            style={{ fontSize: 12 }}
                                        >
                                            doc {item.values.documentReference}
                                        </div>
                                    )}
                                </td>

                                <td className={isNegativeExactDecimal(amount) ? "n neg" : "n pos"}>
                                    {formatExactDecimalCell(amount)}
                                </td>

                                {item.status === "PENDING" ? (
                                    <StatementCandidatesCells
                                        companyId={companyId}
                                        item={item}
                                        canManage={canManage}
                                        onResolved={onResolved}
                                        actions={
                                            <>
                                                <button
                                                    type="button"
                                                    className="btn sec sm"
                                                    data-tutorial-id="statement-create-entry"
                                                    disabled={!canManage}
                                                    title={canManage ? undefined : "Sem permissão para alterar extratos"}
                                                    onClick={() => onCreateEntry(item)}
                                                >
                                                    Criar lançamento
                                                </button>{" "}
                                                <IgnoreStatementButton
                                                    companyId={companyId}
                                                    item={item}
                                                    canIgnore={canManage}
                                                    onIgnored={onResolved}
                                                />
                                            </>
                                        }
                                    />
                                ) : (
                                    <>
                                        <td>
                                            {item.status === "RECONCILED" ? (
                                                <span className="badge b-ok">conciliado</span>
                                            ) : (
                                                <span className="badge b-neu">ignorado</span>
                                            )}
                                        </td>

                                        <td style={{ whiteSpace: "nowrap" }}>
                                            {item.status === "RECONCILED" && canManage && item.linkedEntryId ? (
                                                <UnreconcileStatementButton
                                                    companyId={companyId}
                                                    item={item}
                                                    onUnreconciled={onResolved}
                                                />
                                            ) : null}
                                            {item.status === "IGNORED" ? (
                                                <RestoreStatementButton
                                                    companyId={companyId}
                                                    item={item}
                                                    canManage={canManage}
                                                    onRestored={onResolved}
                                                />
                                            ) : null}
                                        </td>
                                    </>
                                )}
                            </tr>
                        )
                    })}
                </tbody>
            </table>
        </div>
    )
}
