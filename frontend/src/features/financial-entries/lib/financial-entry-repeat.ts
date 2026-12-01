/**
 * Repetição mensal (#607): quantidade aceita pelo backend (2–120) e aviso a
 * partir do recibo. O calendário e os valores de cada mês são do backend.
 */
export const REPEAT_MIN = 2
export const REPEAT_MAX = 120

export function parseRepeatMonths(input: string): { ok: true; quantity: number } | { ok: false; message: string } {
    const text = input.trim()

    if (!/^\d+$/.test(text)) {
        return { ok: false, message: `Informe de ${REPEAT_MIN} a ${REPEAT_MAX} meses.` }
    }

    const quantity = Number.parseInt(text, 10)

    return quantity >= REPEAT_MIN && quantity <= REPEAT_MAX
        ? { ok: true, quantity }
        : { ok: false, message: `Informe de ${REPEAT_MIN} a ${REPEAT_MAX} meses.` }
}

export function repeatDoneMessage(receipt: { items: unknown[] }): string {
    return `${receipt.items.length} lançamentos mensais criados.`
}
