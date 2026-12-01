import { ApiError } from "../../../lib/api/api-client.ts"

/** Mensagens neutras da administração de acesso por empresa (#605). */
export function companyAccessErrorMessage(error: unknown): string {
    const status = error instanceof ApiError ? error.status : null

    if (status === 403) return "Seu usuário não tem permissão para administrar acessos desta empresa."
    if (status === 404) return "Empresa não encontrada neste cliente. Recarregue a página."

    return "Não foi possível concluir. Tente novamente."
}
