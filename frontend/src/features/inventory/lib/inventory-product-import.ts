import type { InventoryProductImportRow } from "../types/inventory-product-import.types.ts"

export const INVENTORY_PRODUCT_IMPORT_HEADERS = [
    "sku",
    "description",
    "unit",
    "salePrice",
    "minimumQuantity",
    "ncm",
    "ean",
    "initialStockQuantity",
    "initialStockUnitCost",
    "initialStockDate",
] as const

export const INVENTORY_PRODUCT_IMPORT_TEMPLATE =
    INVENTORY_PRODUCT_IMPORT_HEADERS.join(";") + "\r\n"

function records(text: string) {
    const result: string[] = []
    let record = ""
    let quoted = false

    for (let index = 0; index < text.length; index++) {
        const char = text[index]
        if (char === '"') {
            record += char
            if (quoted && text[index + 1] === '"') {
                record += text[index + 1]
                index++
            } else {
                quoted = !quoted
            }
            continue
        }

        if ((char === "\n" || char === "\r") && !quoted) {
            if (char === "\r" && text[index + 1] === "\n") index++
            if (record.trim()) result.push(record)
            record = ""
            continue
        }
        record += char
    }

    if (quoted) throw new Error("CSV inválido: aspas não fechadas.")
    if (record.trim()) result.push(record)
    return result
}

function columns(record: string) {
    const result: string[] = []
    let value = ""
    let quoted = false
    let closedQuote = false

    for (let index = 0; index < record.length; index++) {
        const char = record[index]

        if (quoted) {
            if (char === '"') {
                if (record[index + 1] === '"') {
                    value += '"'
                    index++
                } else {
                    quoted = false
                    closedQuote = true
                    const next = record[index + 1]
                    if (next !== undefined && next !== ";") {
                        throw new Error("CSV inválido: conteúdo após aspas fechadas.")
                    }
                }
            } else {
                value += char
            }
            continue
        }

        if (closedQuote) {
            if (char !== ";") {
                throw new Error("CSV inválido: conteúdo após aspas fechadas.")
            }
            result.push(value)
            value = ""
            closedQuote = false
            continue
        }

        if (char === '"') {
            if (value.length !== 0) {
                throw new Error("CSV inválido: aspas no meio de campo não delimitado.")
            }
            quoted = true
        } else if (char === ";") {
            result.push(value)
            value = ""
        } else {
            value += char
        }
    }

    if (quoted) throw new Error("CSV inválido: aspas não fechadas.")
    result.push(value)
    return result
}

export function parseInventoryProductImportCsv(text: string): InventoryProductImportRow[] {
    const lines = records(text.replace(/^\uFEFF/, ""))
    if (!lines.length) throw new Error("Arquivo vazio.")

    const header = columns(lines[0]).map((value) => value.trim())
    if (
        header.length !== INVENTORY_PRODUCT_IMPORT_HEADERS.length ||
        header.some((value, index) => value !== INVENTORY_PRODUCT_IMPORT_HEADERS[index])
    ) {
        throw new Error("Cabeçalho diferente do template FINEMP.")
    }

    return lines.slice(1).map((line) => {
        const values = columns(line)
        if (values.length !== header.length) {
            throw new Error("Linha com quantidade de colunas diferente do template.")
        }

        const value = (index: number) => values[index].trim()
        return {
            sku: value(0),
            description: value(1),
            unit: value(2),
            salePrice: value(3),
            minimumQuantity: value(4),
            ncm: value(5) || undefined,
            ean: value(6) || undefined,
            initialStockQuantity: value(7) || undefined,
            initialStockUnitCost: value(8) || undefined,
            initialStockDate: value(9) || undefined,
        }
    })
}

export function downloadInventoryProductImportTemplate() {
    const blob = new Blob([INVENTORY_PRODUCT_IMPORT_TEMPLATE], {
        type: "text/csv;charset=utf-8",
    })
    const url = URL.createObjectURL(blob)
    const anchor = document.createElement("a")
    anchor.href = url
    anchor.download = "finemp-produtos-estoque.csv"
    anchor.click()
    URL.revokeObjectURL(url)
}
