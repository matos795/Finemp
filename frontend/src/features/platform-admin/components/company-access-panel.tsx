import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { ConfirmDialog } from "../../../components/finemp/confirm-dialog"
import { useToast } from "../../../components/finemp/toast-context"
import { listCompanyAccessUsers, revokeCompanyAccess, type PlatformUser } from "../api/platform-admin-api"
import { companyAccessErrorMessage } from "../lib/company-access"

function statusLabel(user: PlatformUser) {
    if (user.invitationPending) return "Convite pendente"
    if (user.active) return "Conta ativa"
    return "Conta inativa"
}

/**
 * Quem acessa uma empresa (#605) e revogação do acesso. A concessão continua
 * no Onboarding SaaS; o backend decide permissão e audita a revogação.
 */
export function CompanyAccessPanel({
    firmId,
    clientId,
    companyId,
    companyName,
}: {
    firmId: string
    clientId: string
    companyId: string
    companyName: string
}) {
    const queryClient = useQueryClient()
    const toast = useToast()
    const [page, setPage] = useState(0)
    const [revoking, setRevoking] = useState<PlatformUser | null>(null)
    const queryKey = ["platform-company-access", firmId, clientId, companyId] as const

    const users = useQuery({
        queryKey: [...queryKey, page] as const,
        queryFn: () => listCompanyAccessUsers(firmId, clientId, companyId, page),
        retry: false,
    })

    const revoke = useMutation({
        mutationFn: (user: PlatformUser) => revokeCompanyAccess(firmId, clientId, companyId, user.id),
        onSuccess: () => toast("Acesso revogado."),
        onError: (error) => toast(companyAccessErrorMessage(error), true),
        onSettled: async () => {
            setRevoking(null)
            await queryClient.invalidateQueries({ queryKey })
        },
    })

    const data = users.data
    const lastPage = data ? Math.max(data.totalPages - 1, 0) : 0
    // Depois de revogar, a página atual pode deixar de existir.
    const shownPage = data && page > lastPage ? lastPage : page

    if (data && shownPage !== page) {
        setPage(shownPage)
    }

    return (
        <div style={{ marginTop: 8 }}>
            {users.isLoading ? <p className="help">Carregando acessos…</p> : null}
            {users.isError ? (
                <div className="alert e">
                    {companyAccessErrorMessage(users.error)}{" "}
                    <button type="button" className="btn sec sm" onClick={() => void users.refetch()}>
                        Tentar de novo
                    </button>
                </div>
            ) : null}

            {data && data.items.length === 0 ? (
                <p className="help">Ninguém tem acesso a esta empresa. A concessão é feita no Onboarding SaaS.</p>
            ) : null}

            {data && data.items.length > 0 ? (
                <div className="tblwrap">
                    <table>
                        <thead>
                            <tr>
                                <th>Pessoa</th>
                                <th>E-mail</th>
                                <th>Situação da conta</th>
                                <th>Ações</th>
                            </tr>
                        </thead>
                        <tbody>
                            {data.items.map((user) => (
                                <tr key={user.id}>
                                    <td>{user.name}</td>
                                    <td>{user.email}</td>
                                    <td>{statusLabel(user)}</td>
                                    <td>
                                        <button
                                            type="button"
                                            className="btn sec sm"
                                            disabled={revoke.isPending}
                                            onClick={() => setRevoking(user)}
                                        >
                                            Revogar acesso
                                        </button>
                                    </td>
                                </tr>
                            ))}
                        </tbody>
                    </table>
                </div>
            ) : null}

            {data && data.totalPages > 1 ? (
                <div style={{ display: "flex", gap: 8, alignItems: "center", marginTop: 8 }}>
                    <button
                        type="button"
                        className="btn sec sm"
                        disabled={users.isFetching || shownPage === 0}
                        onClick={() => setPage(shownPage - 1)}
                    >
                        Anterior
                    </button>
                    <small>
                        Página {shownPage + 1} de {data.totalPages}
                    </small>
                    <button
                        type="button"
                        className="btn sec sm"
                        disabled={users.isFetching || shownPage >= lastPage}
                        onClick={() => setPage(shownPage + 1)}
                    >
                        Próxima
                    </button>
                </div>
            ) : null}

            {revoking ? (
                <ConfirmDialog
                    title={`Revogar o acesso de ${revoking.name} a ${companyName}?`}
                    message="Remove o acesso explícito desta pessoa a esta empresa; a conta e os acessos a outras empresas continuam. Quem for administrador do sistema continua vendo todas as empresas pela permissão global. Para devolver o acesso, conceda-o de novo no Onboarding SaaS."
                    confirmLabel="Revogar acesso"
                    busy={revoke.isPending}
                    onConfirm={() => revoke.mutate(revoking)}
                    onCancel={() => setRevoking(null)}
                />
            ) : null}
        </div>
    )
}
