const FAILURE_LABELS: Record<string, string> = {
    INVALID_PAYLOAD: "dados recusados pela validação da base",
    DATA_CONFLICT: "conflito com dados já publicados",
    READ_FAILED: "falha de leitura na origem",
    IDENTITY_MISMATCH: "identidade da empresa na origem não confere",
    PUBLICATION_FAILED: "falha ao publicar os dados",
    LEASE_EXPIRED: "execução interrompida",
    RETRY_LIMIT: "limite de tentativas atingido",
    SOURCE_NOT_AVAILABLE: "fonte indisponível",
    ACCESS_REVOKED: "acesso revogado",
    UNSUPPORTED_MODE: "modo de sincronização não suportado",
    RESOURCE_LIMIT: "volume acima do limite",
}

export function syncFailureLabel(code: string | null | undefined): string {
    if (!code) return ""
    return `${FAILURE_LABELS[code] ?? "falha"} (${code})`
}
