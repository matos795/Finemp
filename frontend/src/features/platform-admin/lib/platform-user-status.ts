import { ApiError } from "../../../lib/api/api-client.ts"
import type { PlatformUser } from "../api/platform-admin-api.ts"

/**
 * Ação de bloquear/reativar acesso (#601). O backend decide delegação, último
 * administrador e reativação; aqui só se escolhe o botão coerente com o estado.
 */
export function userStatusAction(
    user: PlatformUser,
    currentUserId: string | undefined,
): { label: string; active: boolean } | null {
    if (user.id === currentUserId) return null
    if (user.active) return { label: "Bloquear acesso", active: false }
    if (user.invitationPending) return null

    return { label: "Reativar acesso", active: true }
}

export function userStatusErrorMessage(error: unknown, reactivating: boolean): string {
    const status = error instanceof ApiError ? error.status : null

    if (status === 409) {
        return reactivating
            ? "A pessoa precisa definir a própria senha antes da reativação."
            : "Não é permitido bloquear o último administrador do sistema ativo."
    }
    if (status === 403) return "Seu usuário não pode alterar o acesso desta pessoa."
    if (status === 404) return "Usuário não encontrado. Recarregue a lista."

    return "Não foi possível alterar o acesso. Tente novamente."
}
