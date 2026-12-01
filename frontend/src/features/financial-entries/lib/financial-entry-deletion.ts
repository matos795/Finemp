import type { CompanyPermission } from "../../auth/types/auth.types.ts"
import type { FinancialEntry, FinancialEntryCommandReceipt } from "../types/financial-entry.types.ts"

/**
 * Exclusão individual (#591) pelo contrato de `financial-entry-deletion.md`:
 * o backend decide o conjunto removido (alvo, pago ou aberto, e, numa série,
 * as ocorrências seguintes ainda sem pagamento). O React só confirma e informa.
 */
export function canDeleteFinancialEntry(
    _entry: Pick<FinancialEntry, "status">,
    hasPermission: (permission: CompanyPermission) => boolean,
): boolean {
    return hasPermission("FINANCIAL_ENTRY_MANAGE")
}

function brDate(iso: string) {
    const [year, month, day] = iso.slice(0, 10).split("-")

    return `${day}/${month}/${year}`
}

export function deletionConfirmation(
    entry: Pick<FinancialEntry, "status" | "series"> & {
        values: Pick<FinancialEntry["values"], "description" | "direction" | "dueDate">
    },
) {
    const parts = ["A exclusão não pode ser desfeita."]

    if (entry.status === "PAID") {
        parts.push(
            entry.values.direction === "INCOME"
                ? "Este lançamento já foi recebido; ele é excluído mesmo assim."
                : "Este lançamento já foi pago; ele é excluído mesmo assim.",
        )
    }

    if (entry.series) {
        parts.push(
            `É a parcela ${entry.series.number} de ${entry.series.quantity}. Também serão excluídas as parcelas desta série em aberto com vencimento atual posterior a ${brDate(entry.values.dueDate)}, qualquer que seja o número da parcela. Parcelas já pagas são mantidas.`,
        )
    }

    return {
        title: `Excluir "${entry.values.description}"?`,
        message: parts.join(" "),
        confirmLabel: "Excluir",
    }
}

export function deletionDoneMessage(receipt: Pick<FinancialEntryCommandReceipt, "deletedEntries">): string {
    const others = Math.max((receipt.deletedEntries?.length ?? 1) - 1, 0)

    return others === 0
        ? "Lançamento excluído."
        : `Lançamento excluído, com mais ${others} parcela(s) em aberto da série.`
}
