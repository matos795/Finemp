import { useRef } from "react"
import {
    useMutation,
    useQueryClient,
} from "@tanstack/react-query"
import { useToast } from "../../../components/finemp/toast-context"
import {
    apiErrorCode,
    apiErrorStatus,
} from "../../../lib/api/api-errors"
import { newIdempotencyKey } from "../../../lib/api/idempotency"
import { currentUserQueryKey } from "../../auth/hooks/use-current-user"
import { restoreIgnoredStatementItem } from "../api/statements-api"
import { statementItemsQueryKey } from "../hooks/use-statement-items"
import type { StatementItem } from "../types/statement.types"

interface RestoreStatementButtonProps {
    companyId: string | undefined
    item: StatementItem
    /** FINANCIAL_ENTRY_MANAGE: sem ela o botão fica inativo (só UX). */
    canManage: boolean
    onRestored: () => void
}

function describeRestoreError(error: unknown) {
    if (apiErrorCode(error) === "FINANCIAL_PERIOD_CLOSED") {
        return "O mês deste movimento está fechado. Nada foi alterado."
    }

    switch (apiErrorStatus(error)) {
        case 403:
            return "Você não tem permissão para alterar extratos nesta empresa."
        case 404:
            return "Voltar para pendente não está disponível neste ambiente."
        case 409:
            return "O movimento já não está ignorado ou foi alterado. A lista foi atualizada."
        case 429:
            return "Muitas operações ao mesmo tempo. Tente de novo em instantes."
        default:
            return "Não foi possível voltar o movimento para pendente."
    }
}

/**
 * Desfaz um "Ignorar" (#670): o movimento volta a pendente para ser conciliado
 * ou ignorado de novo. Sem confirmação, como o próprio "Ignorar".
 */
export function RestoreStatementButton({
    companyId,
    item,
    canManage,
    onRestored,
}: RestoreStatementButtonProps) {
    const queryClient = useQueryClient()
    const showToast = useToast()

    // Mesma chave para repetir o mesmo pedido (mesma versão) após falha.
    const keyForVersion = useRef<{ version: number, key: string } | null>(null)

    const restore = useMutation({
        mutationFn: () => {
            if (keyForVersion.current?.version !== item.version) {
                keyForVersion.current = {
                    version: item.version,
                    key: newIdempotencyKey(),
                }
            }

            return restoreIgnoredStatementItem(
                companyId!,
                item.id,
                item.version,
                keyForVersion.current.key,
            )
        },
        onSuccess: () => {
            showToast("Movimento de volta para pendente.")
            onRestored()
        },
        onError: (error) => {
            if (apiErrorStatus(error) === 401) {
                queryClient.setQueryData(currentUserQueryKey, null)
                return
            }

            showToast(describeRestoreError(error), true)
        },
        onSettled: () =>
            queryClient.invalidateQueries({
                queryKey: statementItemsQueryKey(companyId, item.bankAccountId),
            }),
    })

    return (
        <button
            type="button"
            className="btn sec sm"
            disabled={!canManage || !companyId || restore.isPending}
            title={canManage ? undefined : "Sem permissão para alterar extratos"}
            onClick={() => restore.mutate()}
        >
            Voltar para pendente
        </button>
    )
}
