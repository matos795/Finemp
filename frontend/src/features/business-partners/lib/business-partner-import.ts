import type { BusinessPartnerImportRow } from "../types/business-partner-import.types.ts"

export const BUSINESS_PARTNER_IMPORT_HEADERS = [
    "personType",
    "document",
    "name",
    "tradeName",
    "role",
    "phone",
    "email",
    "contactName",
    "city",
    "stateCode",
    "postalCode",
    "street",
    "streetNumber",
    "complement",
    "district",
    "municipalityCode",
    "stateRegistration",
    "municipalRegistration",
    "notes",
] as const

export const BUSINESS_PARTNER_IMPORT_TEMPLATE =
    BUSINESS_PARTNER_IMPORT_HEADERS.join(";") + "\r\n"

function parseCsvLine(line: string) {
    const values: string[] = []
    let value = ""
    let quoted = false

    for (let index = 0; index < line.length; index++) {
        const char = line[index]
        if (char === '"') {
            if (quoted && line[index + 1] === '"') {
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

function splitCsvRecords(text: string) {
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
            if (record.trim().length > 0) records.push(record)
            record = ""
            continue
        }

        record += char
    }

    if (quoted) throw new Error("CSV inválido: aspas não fechadas.")
    if (record.trim().length > 0) records.push(record)
    return records
}

export function parseBusinessPartnerImportCsv(text: string): BusinessPartnerImportRow[] {
    const lines = splitCsvRecords(text.replace(/^\uFEFF/, ""))

    if (!lines.length) throw new Error("Arquivo vazio.")

    const headers = parseCsvLine(lines[0]).map((value) => value.trim())
    if (
        headers.length !== BUSINESS_PARTNER_IMPORT_HEADERS.length ||
        headers.some((value, index) => value !== BUSINESS_PARTNER_IMPORT_HEADERS[index])
    ) {
        throw new Error("Cabeçalho diferente do template FINEMP.")
    }

    return lines.slice(1).map((line) => {
        const values = parseCsvLine(line)
        if (values.length !== headers.length) {
            throw new Error("Linha com quantidade de colunas diferente do template.")
        }

        const row = Object.fromEntries(
            headers.map((header, index) => [header, values[index].trim()]),
        ) as Record<string, string>

        return {
            personType: row.personType as BusinessPartnerImportRow["personType"],
            document: row.document,
            name: row.name,
            tradeName: row.tradeName || undefined,
            role: row.role as BusinessPartnerImportRow["role"],
            phone: row.phone || undefined,
            email: row.email || undefined,
            contactName: row.contactName || undefined,
            city: row.city || undefined,
            stateCode: row.stateCode || undefined,
            postalCode: row.postalCode || undefined,
            street: row.street || undefined,
            streetNumber: row.streetNumber || undefined,
            complement: row.complement || undefined,
            district: row.district || undefined,
            municipalityCode: row.municipalityCode || undefined,
            stateRegistration: row.stateRegistration || undefined,
            municipalRegistration: row.municipalRegistration || undefined,
            notes: row.notes || undefined,
        }
    })
}

export function downloadBusinessPartnerImportTemplate() {
    const blob = new Blob([BUSINESS_PARTNER_IMPORT_TEMPLATE], {
        type: "text/csv;charset=utf-8",
    })
    const url = URL.createObjectURL(blob)
    const anchor = document.createElement("a")
    anchor.href = url
    anchor.download = "finemp-clientes-fornecedores.csv"
    anchor.click()
    URL.revokeObjectURL(url)
}
