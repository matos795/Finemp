import { ApiError } from "../../../lib/api/api-client.ts"
import { parseMoneyInput } from "../../../lib/formatters/money-input.ts"
import type { BankTransferValues } from "../api/bank-transfers-api.ts"

export interface TransferForm {
    origin: string
    destination: string
    date: string
    amount: string
    description: string
}

/**
 * Validação mínima antes de enviar (#595). Só o óbvio: as regras de contas,
 * precondições e períodos continuam no backend (bank-transfers.md).
 */
export function validateTransferForm(
    form: TransferForm,
): { ok: true; values: BankTransferValues } | { ok: false; message: string } {
    if (!form.origin || !form.destination) {
        return { ok: false, message: "Escolha as contas de origem e destino." }
    }
    if (form.origin === form.destination) {
        return { ok: false, message: "Origem e destino precisam ser contas diferentes." }
    }
    if (!form.date) {
        return { ok: false, message: "Informe a data da transferência." }
    }

    const amount = parseMoneyInput(form.amount)

    if (amount === null) {
        return { ok: false, message: "Confira o valor (até duas casas decimais)." }
    }
    if (/^0+(\.0+)?$/.test(amount)) {
        return { ok: false, message: "O valor precisa ser maior que zero." }
    }

    return {
        ok: true,
        values: {
            originBankAccountId: form.origin,
            destinationBankAccountId: form.destination,
            transferDate: form.date,
            amount,
            description: form.description.trim(),
        },
    }
}

export type BankTransferOperation = "list" | "create" | "delete"

/** Mensagens neutras; recurso desligado no ambiente (rota inexistente) não vira "lista vazia". */
export function bankTransferErrorMessage(error: unknown, operation: BankTransferOperation): string {
    const status = error instanceof ApiError ? error.status : null
    const code = error instanceof ApiError ? error.code : undefined

    switch (code) {
        case "INSUFFICIENT_ACTIVE_ACCOUNTS":
            return "Para transferir, a empresa precisa de pelo menos duas contas ativas."
        case "FINANCIAL_PERIOD_CLOSED":
            return "O período financeiro desta data está fechado. A operação não pode ser realizada."
        case "STALE_VERSION":
        case "BANK_TRANSFER_CONFLICT":
            return "Esta transferência foi alterada por outra operação. Recarregue a lista e tente de novo."
        case "IDEMPOTENCY_MISMATCH":
            return "Esta operação já foi enviada com outros dados. Feche a janela e tente de novo."
        case "BANK_TRANSFER_NOT_FOUND":
            return "Esta transferência já foi excluída ou não existe mais. Recarregue a lista."
    }

    switch (status) {
        case 404:
            return "Transferências entre contas não estão disponíveis neste ambiente."
        case 403:
            return operation === "list"
                ? "Você não tem acesso às contas bancárias desta empresa."
                : "Você não tem permissão para transferências nesta empresa."
        case 400:
            return "Confira contas, data e valor: o sistema recusou algum deles."
        case 429:
        case 503:
            return "Transferências estão temporariamente indisponíveis. Tente novamente em instantes."
        case 401:
            return "Sua sessão terminou. Entre de novo."
    }

    return operation === "list"
        ? "Não foi possível carregar as transferências."
        : operation === "delete"
            ? "Não foi possível excluir a transferência."
            : "Não foi possível registrar a transferência."
}
