import { useRef } from "react"
import { useMutation, useQueryClient } from "@tanstack/react-query"
import { deleteFinancialEntry } from "../api/financial-entries-api"
import { nextCommandAttempt, type CommandAttempt } from "../lib/command-key"
import { refreshCompanyFinancialData } from "../lib/financial-entry-refresh"
import type { FinancialEntry } from "../types/financial-entry.types"

/**
 * Exclusão (DELETE …/financial-entries/{id}) de um lançamento lido (#591). A
 * Idempotency-Key só é reaproveitada no reenvio do mesmo alvo/versão; depois,
 * lançamentos e relatórios da mesma Company são recarregados.
 */
export function useDeleteFinancialEntry(companyId: string) {
    const queryClient = useQueryClient()
    const lastAttempt = useRef<CommandAttempt | null>(null)

    return useMutation({
        mutationFn: (entry: FinancialEntry) => {
            const body = JSON.stringify({ action: "delete", entryId: entry.id, expectedVersion: entry.version })
            const attempt = nextCommandAttempt(lastAttempt.current, body)
            lastAttempt.current = attempt

            return deleteFinancialEntry(companyId, entry.id, entry.version, attempt.key)
        },
        retry: false,
        onSuccess: () => {
            lastAttempt.current = null
        },
        onSettled: () => refreshCompanyFinancialData(queryClient, companyId),
    })
}
