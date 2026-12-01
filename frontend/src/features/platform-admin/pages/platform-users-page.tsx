import { useState } from "react"
import type { FormEvent } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { ConfirmDialog } from "../../../components/finemp/confirm-dialog"
import { useToast } from "../../../components/finemp/toast-context"
import { ApiError } from "../../../lib/api/api-client"
import { useCurrentUser } from "../../auth/hooks/use-current-user"
import {
    listPlatformUsersPage,
    setPlatformUserActive,
    type PlatformUser,
} from "../api/platform-admin-api"
import { PlatformPermissionsEditor } from "../components/platform-permissions-editor"
import { userStatusAction, userStatusErrorMessage } from "../lib/platform-user-status"

const PAGE_SIZE = 20

function describeError(error: unknown) {
    if (error instanceof ApiError && error.status === 403) {
        return "Seu usuário não possui permissão para administrar usuários da plataforma."
    }

    return "Não foi possível carregar os usuários da plataforma."
}

function statusLabel(user: PlatformUser) {
    if (user.invitationPending) return "Convite pendente"
    if (user.active) return "Conta ativa"
    return "Conta inativa"
}

export function PlatformUsersPage() {
    const { data: currentUser } = useCurrentUser()
    const [query, setQuery] = useState("")
    const [search, setSearch] = useState("")
    const [page, setPage] = useState(0)
    const [selectedUserId, setSelectedUserId] = useState("")
    const [confirming, setConfirming] = useState<{ user: PlatformUser; active: boolean } | null>(null)
    const queryClient = useQueryClient()
    const toast = useToast()

    const statusChange = useMutation({
        mutationFn: ({ user, active }: { user: PlatformUser; active: boolean }) =>
            setPlatformUserActive(user.id, active),
        onSuccess: (_, { active }) => toast(active ? "Acesso reativado." : "Acesso bloqueado."),
        onError: (caught, { active }) => toast(userStatusErrorMessage(caught, active), true),
        onSettled: async () => {
            setConfirming(null)
            await queryClient.invalidateQueries({ queryKey: ["platform-users"] })
        },
    })

    const usersQuery = useQuery({
        queryKey: ["platform-users", search, page] as const,
        queryFn: () => listPlatformUsersPage(search, page, PAGE_SIZE),
        retry: false,
    })

    function submitSearch(event: FormEvent<HTMLFormElement>) {
        event.preventDefault()
        setPage(0)
        setSearch(query.trim())
        setSelectedUserId("")
    }

    const result = usersQuery.data
    const selectedUser =
        result?.items.find((user) => user.id === selectedUserId) ??
        result?.items[0] ??
        null
    const actorPermissions = currentUser?.platformPermissions ?? []
    const statusAction = selectedUser ? userStatusAction(selectedUser, currentUser?.id) : null
    const error = usersQuery.error
        ? describeError(usersQuery.error)
        : ""

    return (
        <div>
            <section className="mbox">
                <h1>Usuários e acessos</h1>
                <p className="help">
                    Administração contínua das identidades e permissões da
                    plataforma. Acesso de escritório e Company continua sendo
                    administrado separadamente.
                </p>

                <form
                    onSubmit={submitSearch}
                    style={{
                        display: "flex",
                        gap: 8,
                        alignItems: "end",
                        flexWrap: "wrap",
                    }}
                >
                    <div className="fl" style={{ flex: "1 1 280px" }}>
                        <label htmlFor="platform-user-search">
                            Buscar por nome ou e-mail
                        </label>
                        <input
                            id="platform-user-search"
                            value={query}
                            onChange={(event) => setQuery(event.target.value)}
                            placeholder="Nome ou e-mail"
                        />
                    </div>
                    <button
                        className="btn"
                        type="submit"
                        disabled={usersQuery.isFetching}
                    >
                        Buscar
                    </button>
                </form>

                {error && <div className="alert e">{error}</div>}
            </section>

            <div
                style={{
                    display: "grid",
                    gridTemplateColumns: "minmax(280px, 0.8fr) minmax(360px, 1.2fr)",
                    gap: 16,
                    alignItems: "start",
                }}
            >
                <section className="mbox">
                    <h2>Usuários</h2>

                    {usersQuery.isLoading && <p>Carregando usuários...</p>}

                    {!usersQuery.isLoading && result?.items.length === 0 && (
                        <p className="help">
                            Nenhum usuário encontrado para esta busca.
                        </p>
                    )}

                    <div style={{ display: "grid", gap: 8 }}>
                        {result?.items.map((user) => (
                            <button
                                key={user.id}
                                type="button"
                                className="card"
                                onClick={() => setSelectedUserId(user.id)}
                                aria-pressed={selectedUser?.id === user.id}
                                style={{
                                    textAlign: "left",
                                    cursor: "pointer",
                                    width: "100%",
                                }}
                            >
                                <strong>{user.name}</strong>
                                <div>{user.email}</div>
                                <small>{statusLabel(user)}</small>
                            </button>
                        ))}
                    </div>

                    {result && result.totalPages > 1 && (
                        <div
                            style={{
                                display: "flex",
                                gap: 8,
                                justifyContent: "space-between",
                                alignItems: "center",
                                marginTop: 12,
                            }}
                        >
                            <button
                                className="btn sec"
                                type="button"
                                disabled={usersQuery.isFetching || result.page === 0}
                                onClick={() => {
                                    setSelectedUserId("")
                                    setPage((current) => Math.max(0, current - 1))
                                }}
                            >
                                Anterior
                            </button>
                            <small>
                                Página {result.page + 1} de {result.totalPages}
                            </small>
                            <button
                                className="btn sec"
                                type="button"
                                disabled={
                                    usersQuery.isFetching ||
                                    result.page + 1 >= result.totalPages
                                }
                                onClick={() => {
                                    setSelectedUserId("")
                                    setPage((current) => current + 1)
                                }}
                            >
                                Próxima
                            </button>
                        </div>
                    )}
                </section>

                <section className="mbox">
                    <h2>Detalhe do usuário</h2>

                    {!selectedUser && (
                        <p className="help">
                            Selecione um usuário para consultar as permissões.
                        </p>
                    )}

                    {selectedUser && (
                        <div>
                            <div className="card">
                                <strong>{selectedUser.name}</strong>
                                <div>{selectedUser.email}</div>
                                <small>{statusLabel(selectedUser)}</small>
                                {statusAction ? (
                                    <div style={{ marginTop: 8 }}>
                                        <button
                                            type="button"
                                            className="btn sec sm"
                                            disabled={statusChange.isPending}
                                            onClick={() =>
                                                statusAction.active
                                                    ? statusChange.mutate({ user: selectedUser, active: true })
                                                    : setConfirming({ user: selectedUser, active: false })
                                            }
                                        >
                                            {statusChange.isPending ? "Salvando…" : statusAction.label}
                                        </button>
                                    </div>
                                ) : null}
                            </div>

                            <p className="help">
                                Permissões de plataforma não criam grants
                                artificiais de escritório ou Company. SYSTEM_ADMIN
                                é uma capability global e exige outro
                                administrador do sistema para ser gerenciada.
                            </p>

                            <PlatformPermissionsEditor
                                key={selectedUser.id}
                                id={selectedUser.id}
                                actorPermissions={actorPermissions}
                            />
                        </div>
                    )}
                </section>
            </div>

            {confirming ? (
                <ConfirmDialog
                    title={`Bloquear o acesso de ${confirming.user.name}?`}
                    message="As sessões abertas da pessoa são encerradas e ela deixa de conseguir entrar no FINEMP até ser reativada. Permissões e acessos às empresas são mantidos."
                    confirmLabel="Bloquear acesso"
                    busy={statusChange.isPending}
                    onConfirm={() => statusChange.mutate(confirming)}
                    onCancel={() => setConfirming(null)}
                />
            ) : null}
        </div>
    )
}
