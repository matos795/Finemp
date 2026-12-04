export function shiftYearMonth(value: string, deltaMonths: number) {
    if (!/^\d{4}-\d{2}$/.test(value) || !Number.isInteger(deltaMonths)) {
        throw new Error("Competência inválida.")
    }

    const year = Number(value.slice(0, 4))
    const month = Number(value.slice(5, 7))
    if (month < 1 || month > 12) {
        throw new Error("Competência inválida.")
    }

    const absolute = year * 12 + (month - 1) + deltaMonths
    const shiftedYear = Math.floor(absolute / 12)
    const shiftedMonth = ((absolute % 12) + 12) % 12 + 1

    if (shiftedYear < 1 || shiftedYear > 9999) {
        throw new Error("Competência inválida.")
    }

    return `${String(shiftedYear).padStart(4, "0")}-${String(shiftedMonth).padStart(2, "0")}`
}
