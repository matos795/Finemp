export interface MovementMetadataFilters {
    batchCode: string
    documentNumber: string
    originCode: string
}

function trimmed(value: string | null | undefined) {
    return value?.trim() ?? ""
}

export function readMovementMetadataFilters(search: URLSearchParams): MovementMetadataFilters {
    return {
        batchCode: trimmed(search.get("lote")),
        documentNumber: trimmed(search.get("documento")),
        originCode: trimmed(search.get("origem")),
    }
}

export function writeMovementMetadataFilters(
    current: URLSearchParams,
    filters: MovementMetadataFilters,
): URLSearchParams {
    const next = new URLSearchParams(current)
    const entries: [keyof MovementMetadataFilters, string][] = [
        ["batchCode", "lote"],
        ["documentNumber", "documento"],
        ["originCode", "origem"],
    ]

    for (const [field, parameter] of entries) {
        const value = trimmed(filters[field])
        if (value) next.set(parameter, value)
        else next.delete(parameter)
    }

    return next
}
