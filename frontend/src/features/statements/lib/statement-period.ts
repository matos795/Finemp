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

/** Estado vazio: período sem itens não é o mesmo que conta sem extrato importado. */
export function statementEmptyMessage(total: number | undefined, periodActive: boolean): string {
    if (total === 0) {
        return periodActive ? "Nenhum item do extrato neste período." : "Nenhum extrato importado para esta conta."
    }

    return "Nada nesta situação."
}
