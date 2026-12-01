/** Período do extrato (#603): datas ISO; vazio = sem limite naquele lado. */
export interface StatementPeriod {
    from: string
    to: string
}

export const emptyStatementPeriod: StatementPeriod = { from: "", to: "" }

/** Período invertido é avisado antes de consultar o servidor (que responderia 400). */
export function statementPeriodError(from: string, to: string): string | null {
    return from && to && from > to ? "A data inicial deve ser anterior ou igual à final; o período não foi aplicado." : null
}
