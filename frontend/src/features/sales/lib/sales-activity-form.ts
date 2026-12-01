import { ApiError } from "../../../lib/api/api-client.ts"
import type { SalesActivity } from "../types/sales.types.ts"

/**
 * Estado inicial do diálogo de follow-up (#593): vazio para criar, ou os
 * valores salvos para editar, preservando cliente e oportunidade atuais mesmo
 * que não apareçam na página de busca.
 */
export function activityFormFrom(activity: SalesActivity | null) {
    return {
        subject: activity?.subject ?? "",
        responsible: activity?.responsible ?? "",
        dueOn: activity?.dueOn ?? "",
        notes: activity?.notes ?? "",
        partner:
            activity?.businessPartnerId
                ? { id: activity.businessPartnerId, name: activity.businessPartnerName ?? "Cliente atual" }
                : null,
        opportunity:
            activity?.opportunityId
                ? { id: activity.opportunityId, title: activity.opportunityTitle ?? "Oportunidade atual" }
                : null,
    }
}

export type SalesActivityOperation = "create" | "update" | "delete"

export function salesActivityErrorMessage(error: unknown, operation: SalesActivityOperation): string {
    const status = error instanceof ApiError ? error.status : null

    if (status === 403) return "Seu acesso não permite alterar o CRM."
    if (status === 409 && operation !== "create") {
        return "Este follow-up foi alterado por outra pessoa. Recarregue a lista e tente de novo."
    }
    if (status === 404 && operation !== "create") {
        return "Este follow-up não existe mais. Recarregue a lista."
    }
    if (status === 400) return "Confira os campos: o sistema recusou algum valor."

    return operation === "delete"
        ? "Não foi possível excluir o follow-up."
        : operation === "update"
            ? "Não foi possível salvar o follow-up."
            : "Não foi possível criar o follow-up."
}
