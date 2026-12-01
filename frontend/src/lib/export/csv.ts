/**
 * CSV para abrir direto no Excel em pt-BR (#617): separador `;`, CRLF e
 * decimal com vírgula. O download acrescenta o BOM UTF-8.
 *
 * Módulo sem dependências de runtime: é importado pelos testes node.
 */

/** Célula numérica já formatada: não recebe proteção contra fórmula. */
export interface CsvNumber {
    number: string
}

export type CsvValue = string | number | null | undefined | CsvNumber

const FORMULA_START = /^[=+\-@\t\r]/

/** Texto livre (descrição, nome) que começa como fórmula vira texto com apóstrofo. */
export function csvCell(value: CsvValue): string {
    if (value === null || value === undefined) return ""

    if (typeof value === "object") return quoteIfNeeded(value.number)

    const text = String(value)
    const safe = typeof value === "string" && FORMULA_START.test(text) ? `'${text}` : text

    return quoteIfNeeded(safe)
}

function quoteIfNeeded(text: string): string {
    return /[;"\r\n]/.test(text) ? `"${text.replace(/"/g, '""')}"` : text
}

/** "1234.56" → "1234,56" sem passar por Number: nenhum dígito se perde. */
export function decimalTextToCsv(value: string): string {
    return value.replace(".", ",")
}

export function buildCsv(headers: readonly string[], rows: readonly (readonly CsvValue[])[]): string {
    return [headers, ...rows].map((row) => row.map(csvCell).join(";")).join("\r\n") + "\r\n"
}
