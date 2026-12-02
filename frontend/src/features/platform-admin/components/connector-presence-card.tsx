import { useEffect, useState } from "react"
import { ApiError } from "../../../lib/api/api-client"
import { getConnectorPresence, type ConnectorPresence } from "../api/platform-admin-api"
import {
    connectorPresenceActivityLabel,
    connectorPresenceSeenLabel,
    connectorPresenceStatusClass,
    connectorPresenceStatusLabel,
} from "../lib/connector-presence"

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
                        <span className={connectorPresenceStatusClass(presence.status)}>
                            {connectorPresenceStatusLabel(presence.status)}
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
                    {presence ? connectorPresenceActivityLabel(presence.lastActivity) : "—"}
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
