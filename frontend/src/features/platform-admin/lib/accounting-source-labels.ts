import type { AccountingSource } from "../api/platform-admin-api"

export function accountingSourceTypeLabel(
    type: AccountingSource["type"],
): string {
    return {
        QUESTOR: "Questor",
        FILE_IMPORT: "Arquivo",
    }[type] ?? type
}

export function accountingSourceConnectionLabel(
    mode: AccountingSource["connectionMode"],
): string {
    return {
        CONNECTOR: "FINEMP Connector",
        DIRECT: "Conexão direta",
        UPLOAD: "Envio de arquivo",
    }[mode] ?? mode
}


export function questorAccountingSources(
    sources: AccountingSource[],
): AccountingSource[] {
    return sources.filter((source) => source.type === "QUESTOR")
}
