import type { ResultCenterType } from "../api/result-center-api.ts"

export const RESULT_CENTER_IMPORT_HEADERS = ["code", "name", "type"] as const
export const RESULT_CENTER_IMPORT_TEMPLATE =
    RESULT_CENTER_IMPORT_HEADERS.join(";") + "\r\n"

export interface ResultCenterImportCsvRow {
    code: string
    name: string
    type: ResultCenterType
}

function parseRecords(text: string) {
    const records: string[] = []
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
            if (record.trim()) records.push(record)
            record = ""
            continue
        }

        record += char
    }

    if (quoted) throw new Error("CSV inválido: aspas não fechadas.")
    if (record.trim()) records.push(record)
    return records
}

function parseRecord(record: string) {
    const values: string[] = []
    let value = ""
    let quoted = false

    for (let index = 0; index < record.length; index++) {
        const char = record[index]
        if (char === '"') {
            if (quoted && record[index + 1] === '"') {
                value += '"'
                index++
            } else {
                quoted = !quoted
            }
        } else if (char === ";" && !quoted) {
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

export function parseResultCenterImportCsv(text: string): ResultCenterImportCsvRow[] {
    const records = parseRecords(text.replace(/^\uFEFF/, ""))
    if (!records.length) throw new Error("Arquivo vazio.")

    const headers = parseRecord(records[0]).map((value) => value.trim())
    if (
        headers.length !== RESULT_CENTER_IMPORT_HEADERS.length ||
        headers.some((header, index) => header !== RESULT_CENTER_IMPORT_HEADERS[index])
    ) {
        throw new Error("Cabeçalho diferente do template FINEMP.")
    }

    return records.slice(1).map((record) => {
        const values = parseRecord(record)
        if (values.length !== headers.length) {
            throw new Error("Linha com quantidade de colunas diferente do template.")
        }

        return {
            code: values[0].trim(),
            name: values[1].trim(),
            type: values[2].trim() as ResultCenterType,
        }
    })
}

export function downloadResultCenterImportTemplate() {
    const blob = new Blob([RESULT_CENTER_IMPORT_TEMPLATE], {
        type: "text/csv;charset=utf-8",
    })
    const url = URL.createObjectURL(blob)
    const anchor = document.createElement("a")
    anchor.href = url
    anchor.download = "finemp-centros-de-resultado.csv"
    anchor.click()
    URL.revokeObjectURL(url)
}
