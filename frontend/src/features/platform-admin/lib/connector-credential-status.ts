export type ConnectorCredentialState = "ACTIVE" | "EXPIRED" | "REVOKED"

export interface ConnectorCredentialValidity {
    expiresAt: string
    revokedAt: string | null
}

export function connectorCredentialState(
    credential: ConnectorCredentialValidity,
    now = Date.now(),
): ConnectorCredentialState {
    if (credential.revokedAt) return "REVOKED"

    const expiresAt = Date.parse(credential.expiresAt)
    return Number.isFinite(expiresAt) && expiresAt > now
        ? "ACTIVE"
        : "EXPIRED"
}

export function connectorCredentialStatus(
    credential: ConnectorCredentialValidity,
    now = Date.now(),
) {
    return stateValue(connectorCredentialState(credential, now), {
        ACTIVE: "Ativa",
        EXPIRED: "Expirada",
        REVOKED: "Revogada",
    })
}

export function connectorCredentialBadgeClass(
    credential: ConnectorCredentialValidity,
    now = Date.now(),
) {
    return stateValue(connectorCredentialState(credential, now), {
        ACTIVE: "badge b-ok",
        EXPIRED: "badge b-gold",
        REVOKED: "badge b-neu",
    })
}

function stateValue<T>(
    state: ConnectorCredentialState,
    values: Record<ConnectorCredentialState, T>,
): T {
    return values[state]
}
