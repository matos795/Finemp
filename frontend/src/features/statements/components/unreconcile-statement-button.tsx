import { useRef, useState } from "react"
import {
    useMutation,
    useQueryClient,
} from "@tanstack/react-query"
import { ConfirmDialog } from "../../../components/finemp/confirm-dialog"
import { useToast } from "../../../components/finemp/toast-context"
import { apiErrorStatus } from "../../../lib/api/api-errors"
import { newIdempotencyKey } from "../../../lib/api/idempotency"
import { currentUserQueryKey } from "../../auth/hooks/use-current-user"
import { unreconcileStatementItem } from "../api/statements-api"
import { statementCandidatesQueryKey } from "../hooks/use-statement-candidates"
import { statementItemsQueryKey } from "../hooks/use-statement-items"
import type { StatementItem } from "../types/statement.types"
import {
    UNRECONCILE_CONFIRMATION,
    describeUnreconcileError,
} from "../lib/statement-unreconcile"

interface UnreconcileStatementButtonProps {
    companyId: string | undefined
    /** Movimento conciliado (com o lançamento vinculado). */
    item: StatementItem
    onUnreconciled: () => void
}

/**
 * Desconciliar (#698): volta o movimento conciliado para pendente, removendo
 * só o vínculo. O lançamento e a baixa ficam como estão. Sempre com confirmação.
 * Só aparece para quem tem FINANCIAL_ENTRY_MANAGE (o servidor também verifica).
 */
export function UnreconcileStatementButton({
    companyId,
    item,
    onUnreconciled,
}: UnreconcileStatementButtonProps) {
    const queryClient = useQueryClient()
    const showToast = useToast()
    const [confirming, setConfirming] = useState(false)

    // Mesma chave para repetir o mesmo pedido (mesma versão) após falha.
    const keyForVersion = useRef<{ version: number, key: string } | null>(null)

    const unreconcile = useMutation({
        mutationFn: () => {
            if (keyForVersion.current?.version !== item.version) {
                keyForVersion.current = {
                    version: item.version,
                    key: newIdempotencyKey(),
                }
            }

            return unreconcileStatementItem(
                companyId!,
                item.id,
                item.version,
                item.linkedEntryId!,
                keyForVersion.current.key,
            )
        },
        onSuccess: () => {
            setConfirming(false)
            showToast("Movimento desconciliado. O lançamento e a baixa continuam como estavam.")
            onUnreconciled()
        },
        onError: (error) => {
            setConfirming(false)
            if (apiErrorStatus(error) === 401) {
                queryClient.setQueryData(currentUserQueryKey, null)
                return
            }

            showToast(describeUnreconcileError(error), true)
        },
        onSettled: () =>
            Promise.all([
                // Lista e contagens das abas, e as sugestões: o lançamento volta a ser candidato.
                queryClient.invalidateQueries({
                    queryKey: statementItemsQueryKey(companyId, item.bankAccountId),
                }),
                queryClient.invalidateQueries({
                    queryKey: statementCandidatesQueryKey(companyId),
                }),
            ]),
    })

    return (
        <>
            <button
                type="button"
                className="btn sec sm"
                data-tutorial-id="statement-unreconcile"
                disabled={!companyId || !item.linkedEntryId || unreconcile.isPending}
                onClick={() => setConfirming(true)}
            >
                {unreconcile.isPending ? "Desconciliando…" : "Desconciliar"}
            </button>

            {confirming ? (
                <ConfirmDialog
                    title="Desconciliar movimento"
                    message={UNRECONCILE_CONFIRMATION}
                    confirmLabel="Desconciliar"
                    busy={unreconcile.isPending}
                    onConfirm={() => unreconcile.mutate()}
                    onCancel={() => setConfirming(false)}
                />
            ) : null}
        </>
    )
}
