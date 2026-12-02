import { useEffect, useState } from "react"
import { ApiError } from "../../../lib/api/api-client"
import {
    getConnectorPresence,
    type ConnectorPresence,
} from "../api/platform-admin-api"

function describePresenceError(error: unknown) {
    if (error instanceof ApiError) {
        if (error.status === 403) {
            return "Seu acesso não permite consultar o estado deste Connector."
        }
        if (error.status === 404) {
            return "A fonte do Connector não está mais disponível."
        }
    }
    return "Não foi possível consultar o estado do Connector."
}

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

function statusLabel(status: ConnectorPresence["status"]) {
    switch (status) {
        case "ONLINE":
            return "Online"
        case "OFFLINE":
            return "Offline"
        default:
            return "Nunca conectado"
    }
}

function statusClass(status: ConnectorPresence["status"]) {
    if (status === "ONLINE") return "badge b-ok"
    if (status === "OFFLINE") return "badge b-gold"
    return "badge b-neu"
}

function activityLabel(activity: ConnectorPresence["lastActivity"]) {
    if (activity === "SYNC") return "Sincronizando"
    if (activity === "POLL") return "Conectado ao FINEMP"
    return "Sem atividade observada"
}

export function ConnectorPresenceCard({
    accountingFirmId,
    accountingSourceId,
}: {
    accountingFirmId: string
    accountingSourceId: string
}) {
    const [presence, setPresence] = useState<ConnectorPresence | null>(null)
    const [error, setError] = useState<string | null>(null)

    useEffect(() => {
        let active = true

        async function refresh() {
            try {
                const next = await getConnectorPresence(
                    accountingFirmId,
                    accountingSourceId,
                )
                if (!active) return
                setPresence(next)
                setError(null)
            } catch (caught) {
                if (active) setError(describePresenceError(caught))
            }
        }

        void refresh()
        const interval = window.setInterval(() => void refresh(), 30_000)

        return () => {
            active = false
            window.clearInterval(interval)
        }
    }, [accountingFirmId, accountingSourceId])

    return (
        <div className="cards" style={{ marginBottom: 12 }}>
            <div className="card">
                <div className="lb">Estado do Connector</div>
                <div className="vl" style={{ fontSize: 18 }}>
                    {presence ? (
                        <span className={statusClass(presence.status)}>
                            {statusLabel(presence.status)}
                        </span>
                    ) : (
                        <span className="badge b-neu">Consultando</span>
                    )}
                </div>
                <div className="sub" style={{ marginTop: 6 }}>
                    {presence
                        ? connectorPresenceSeenLabel(presence.lastSeenAt)
                        : "Consultando a última presença autenticada…"}
                </div>
                {error ? <div className="help" style={{ marginTop: 6 }}>{error}</div> : null}
            </div>

            <div className="card">
                <div className="lb">Atividade observada</div>
                <div className="vl" style={{ fontSize: 18 }}>
                    {presence ? activityLabel(presence.lastActivity) : "—"}
                </div>
                <div className="sub">
                    {presence?.protocolVersion
                        ? `Protocolo v${presence.protocolVersion}`
                        : "Protocolo ainda não observado"}
                </div>
            </div>
        </div>
    )
}
