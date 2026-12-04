import type { AssetCategory } from "../types/asset.types.ts"
import type { AssetImportRow } from "../types/asset-import.types.ts"

export const ASSET_IMPORT_HEADERS = [
    "assetTag",
    "description",
    "category",
    "brandModel",
    "serialNumber",
    "acquisitionDate",
    "acquisitionValue",
    "quantity",
    "location",
    "responsible",
    "usefulLifeMonths",
    "residualPercent",
    "depreciable",
    "depreciationStartDate",
    "warrantyUntil",
    "notes",
] as const

export const ASSET_IMPORT_TEMPLATE =
    ASSET_IMPORT_HEADERS.join(";") + "\r\n"

function splitRecords(text: string) {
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

function parseRecord(record: string) {
    const values: string[] = []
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
            values.push(value)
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
            values.push(value)
            value = ""
        } else {
            value += char
        }
    }

    if (quoted) throw new Error("CSV inválido: aspas não fechadas.")
    values.push(value)
    return values
}

function optionalInteger(value: string, label: string) {
    const text = value.trim()
    if (!text) return undefined
    if (!/^\d+$/.test(text)) throw new Error(`${label} deve ser um número inteiro.`)
    const parsed = Number.parseInt(text, 10)
    if (!Number.isSafeInteger(parsed)) throw new Error(`${label} é muito grande.`)
    return parsed
}

function optionalBoolean(value: string) {
    const text = value.trim().toLowerCase()
    if (!text) return undefined
    if (text === "true" || text === "sim" || text === "1") return true
    if (text === "false" || text === "nao" || text === "não" || text === "0") return false
    throw new Error("depreciable deve ser true/false ou sim/não.")
}

export function parseAssetImportCsv(text: string): AssetImportRow[] {
    const records = splitRecords(text.replace(/^\uFEFF/, ""))
    if (!records.length) throw new Error("Arquivo vazio.")

    const headers = parseRecord(records[0]).map((value) => value.trim())
    if (
        headers.length !== ASSET_IMPORT_HEADERS.length ||
        headers.some((header, index) => header !== ASSET_IMPORT_HEADERS[index])
    ) {
        throw new Error("Cabeçalho diferente do template FINEMP.")
    }

    return records.slice(1).map((record) => {
        const values = parseRecord(record)
        if (values.length !== headers.length) {
            throw new Error("Linha com quantidade de colunas diferente do template.")
        }
        const value = (index: number) => values[index].trim()

        return {
            assetTag: value(0),
            description: value(1),
            category: value(2) as AssetCategory,
            brandModel: value(3) || undefined,
            serialNumber: value(4) || undefined,
            acquisitionDate: value(5),
            acquisitionValue: value(6),
            quantity: optionalInteger(value(7), "quantity"),
            location: value(8) || undefined,
            responsible: value(9) || undefined,
            usefulLifeMonths: optionalInteger(value(10), "usefulLifeMonths"),
            residualPercent: value(11) || undefined,
            depreciable: optionalBoolean(value(12)),
            depreciationStartDate: value(13) || undefined,
            warrantyUntil: value(14) || undefined,
            notes: value(15) || undefined,
        }
    })
}

export function downloadAssetImportTemplate() {
    const blob = new Blob([ASSET_IMPORT_TEMPLATE], {
        type: "text/csv;charset=utf-8",
    })
    const url = URL.createObjectURL(blob)
    const anchor = document.createElement("a")
    anchor.href = url
    anchor.download = "finemp-bens.csv"
    anchor.click()
    URL.revokeObjectURL(url)
}
