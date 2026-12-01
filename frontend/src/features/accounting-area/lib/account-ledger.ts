/**
 * Razão por conta (#583): Movimentos Contábeis filtrados pela conta, usando o
 * filtro `accountId` que a API de movimentos já oferece. O filtro vive na URL
 * para ser aberto a partir de outras telas (Plano de Contas).
 *
 * Módulo sem dependências de runtime: é importado pelos testes node.
 */
import { findAccountingScreenById } from "./accounting-screens.ts"

export function ledgerLink(accountId: string, sourceId: string | null): string {
    const params = new URLSearchParams({ conta: accountId })

    if (sourceId) params.set("fonte", sourceId)

    return `${findAccountingScreenById("ctbmov")?.path}?${params}`
}

export function readLedgerParams(search: URLSearchParams): { accountId: string | null; sourceId: string | null } {
    const accountId = search.get("conta")?.trim() || null
    const sourceId = search.get("fonte")?.trim() || null

    return { accountId, sourceId }
}

/** Rótulo do filtro a partir das próprias linhas da conta; sem linha, nada é inventado. */
export function accountFilterLabel(
    items: readonly { accountId: string; accountKey: string; accountDescription: string | null }[],
    accountId: string,
): string | null {
    const line = items.find((item) => item.accountId === accountId)

    if (!line) return null

    return line.accountDescription ? `${line.accountDescription} · ${line.accountKey}` : line.accountKey
}
