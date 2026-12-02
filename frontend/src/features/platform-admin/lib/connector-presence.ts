import type { ConnectorPresence } from "../api/platform-admin-api"

export function connectorPresenceSeenLabel(
    lastSeenAt: string | null,
    now = Date.now(),
) {
    if (!lastSeenAt) return "Ainda não houve conexão autenticada."

    const seen = Date.parse(lastSeenAt)
    if (!Number.isFinite(seen)) return "Última conexão indisponível."

    const seconds = Math.max(0, Math.floor((now - seen) / 1000))
    if (seconds < 60) return "Visto agora"
    if (seconds < 3600) return `Visto há ${Math.floor(seconds / 60)} min`
    if (seconds < 86400) return `Visto há ${Math.floor(seconds / 3600)} h`

    return `Última conexão em ${new Date(seen).toLocaleString("pt-BR")}`
}

export function connectorPresenceStatusLabel(
    status: ConnectorPresence["status"],
) {
    switch (status) {
        case "ONLINE":
            return "Online"
        case "OFFLINE":
            return "Offline"
        default:
            return "Nunca conectado"
    }
}

export function connectorPresenceStatusClass(
    status: ConnectorPresence["status"],
) {
    if (status === "ONLINE") return "badge b-ok"
    if (status === "OFFLINE") return "badge b-gold"
    return "badge b-neu"
}

export function connectorPresenceActivityLabel(
    activity: ConnectorPresence["lastActivity"],
) {
    if (activity === "SYNC") return "Sincronizando"
    if (activity === "POLL") return "Conectado ao FINEMP"
    return "Sem atividade observada"
}
