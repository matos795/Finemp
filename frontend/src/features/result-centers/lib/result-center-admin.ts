import { ApiError } from "../../../lib/api/api-client.ts"

/** Mensagem pelo resultado do backend (#609): centro em uso é desativado, não apagado. */
export function centerDeletionMessage(action: "DELETED" | "DEACTIVATED"): string {
    return action === "DELETED"
        ? "Centro de resultado excluído."
        : "O centro tem lançamentos: foi desativado e continua no histórico."
}

export function resultCenterErrorMessage(error: unknown): string {
    const code = error instanceof ApiError ? error.code : undefined
    const status = error instanceof ApiError ? error.status : null

    switch (code) {
        case "HAS_CHILDREN":
            return "O centro tem subcentros. Exclua ou mova os subcentros antes."
        case "PLAN_NOT_EMPTY":
            return "A empresa já tem centros de resultado: o plano sugerido só é aplicado a uma estrutura vazia."
        case "STALE_VERSION":
        case "RESULT_CENTER_CONFLICT":
            return "O centro foi alterado por outra operação. Atualize a lista e tente novamente."
    }

    if (status === 403) return "Seu usuário não possui permissão para administrar centros de resultado."
    if (status === 404) return "Centro de resultado não encontrado. Atualize a lista."

    return "Não foi possível concluir a operação."
}
