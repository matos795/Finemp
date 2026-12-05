import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { Modal } from "../../../components/finemp/modal"
import { QueryError } from "../../../components/finemp/query-error"
import { useToast } from "../../../components/finemp/toast-context"
import { ApiError } from "../../../lib/api/api-client"
import { formatExactCurrency, formatIsoDate } from "../../../lib/formatters/decimal"
import { parseMoneyInput } from "../../../lib/formatters/money-input"
import {
    createAssetMaintenance,
    listAssetMaintenances,
    updateAssetMaintenance,
} from "../api/assets-api"
import type { Asset } from "../types/asset.types"
import type {
    AssetMaintenance,
    AssetMaintenanceRequest,
} from "../types/asset-maintenance.types"

export function AssetMaintenanceDialog({
    companyId,
    asset,
    canManage,
    onChanged,
    onClose,
}: {
    companyId: string
    asset: Asset
    canManage: boolean
    onChanged: () => Promise<void>
    onClose: () => void
}) {
    const queryClient = useQueryClient()
    const toast = useToast()
    const [editing, setEditing] = useState<AssetMaintenance | null>(null)
    const [maintenanceDate, setMaintenanceDate] = useState("")
    const [description, setDescription] = useState("")
    const [amount, setAmount] = useState("")
    const [odometerKm, setOdometerKm] = useState("")
    const [markAssetInMaintenance, setMarkAssetInMaintenance] = useState(false)
    const [error, setError] = useState("")

    const history = useQuery({
        queryKey: ["asset-maintenances", companyId, asset.id] as const,
        queryFn: ({ signal }) =>
            listAssetMaintenances(companyId, asset.id, 0, signal),
        retry: false,
    })

    function resetForm() {
        setEditing(null)
        setMaintenanceDate("")
        setDescription("")
        setAmount("")
        setOdometerKm("")
        setMarkAssetInMaintenance(false)
        setError("")
    }

    function startEditing(maintenance: AssetMaintenance) {
        setEditing(maintenance)
        setMaintenanceDate(maintenance.maintenanceDate)
        setDescription(maintenance.description)
        setAmount(maintenance.amount ?? "")
        setOdometerKm(
            maintenance.odometerKm === null ? "" : String(maintenance.odometerKm),
        )
        setMarkAssetInMaintenance(false)
        setError("")
    }

    function buildRequest(): AssetMaintenanceRequest {
        const trimmedDescription = description.trim()
        if (!maintenanceDate) throw new Error("Informe a data da manutenção.")
        if (trimmedDescription.length < 3) {
            throw new Error("A descrição deve ter pelo menos 3 caracteres.")
        }

        let exactAmount: string | null = null
        if (amount.trim()) {
            exactAmount = parseMoneyInput(amount)
            if (exactAmount === null) {
                throw new Error("Informe um valor válido, com até 2 casas decimais.")
            }
        }

        let km: number | null = null
        if (odometerKm.trim()) {
            if (!/^\d+$/.test(odometerKm.trim())) {
                throw new Error("Informe a quilometragem em número inteiro.")
            }
            km = Number(odometerKm.trim())
            if (!Number.isSafeInteger(km)) throw new Error("Quilometragem inválida.")
        }

        return {
            expectedVersion: editing?.version ?? null,
            expectedAssetVersion:
                !editing && markAssetInMaintenance ? asset.version : null,
            maintenanceDate,
            description: trimmedDescription,
            amount: exactAmount,
            odometerKm: km,
            markAssetInMaintenance: !editing && markAssetInMaintenance,
        }
    }

    const save = useMutation({
        mutationFn: async () => {
            setError("")
            const request = buildRequest()
            return editing
                ? updateAssetMaintenance(companyId, asset.id, editing.id, request)
                : createAssetMaintenance(companyId, asset.id, request)
        },
        onSuccess: async () => {
            await Promise.all([
                queryClient.invalidateQueries({
                    queryKey: ["asset-maintenances", companyId, asset.id],
                }),
                onChanged(),
            ])
            toast(editing ? "Manutenção atualizada." : "Manutenção registrada.")
            resetForm()
        },
        onError: async (caught) => {
            if (caught instanceof ApiError && caught.status === 409) {
                await Promise.all([history.refetch(), onChanged()])
                if (editing) {
                    resetForm()
                    setError("A manutenção foi alterada. Selecione novamente a versão atualizada antes de editar.")
                } else {
                    setError("O bem foi alterado. Os dados foram atualizados; confira e tente novamente.")
                }
                return
            }
            setError(
                caught instanceof Error
                    ? caught.message
                    : "Não foi possível salvar a manutenção.",
            )
        },
    })

    const items = history.data?.items ?? []
    const isVehicle = asset.category === "VEHICLE"

    return (
        <Modal
            width={900}
            labelledBy="asset-maintenance-title"
            onClose={save.isPending ? undefined : onClose}
        >
            <h2 id="asset-maintenance-title">Manutenções do bem</h2>
            <p className="sub">
                {asset.description}
                {asset.assetTag ? " · " + asset.assetTag : ""}
            </p>

            <div className="alert i">
                O valor informado é referência operacional da manutenção. Nesta etapa ele
                não cria despesa, contas a pagar nem efeito duplicado na DRE.
            </div>

            {history.isError ? (
                <QueryError
                    error={history.error}
                    fallback="Não foi possível carregar as manutenções."
                    onRetry={() => history.refetch()}
                />
            ) : (
                <div className="tblwrap" style={{ maxHeight: 280, overflow: "auto" }}>
                    <table>
                        <thead>
                            <tr>
                                <th>Data</th>
                                <th>Descrição</th>
                                <th className="n">Valor</th>
                                {isVehicle ? <th className="n">Km</th> : null}
                                {canManage ? <th>Ações</th> : null}
                            </tr>
                        </thead>
                        <tbody>
                            {items.map((maintenance) => (
                                <tr key={maintenance.id}>
                                    <td>{formatIsoDate(maintenance.maintenanceDate)}</td>
                                    <td>{maintenance.description}</td>
                                    <td className="n">
                                        {maintenance.amount === null
                                            ? "—"
                                            : formatExactCurrency(maintenance.amount)}
                                    </td>
                                    {isVehicle ? (
                                        <td className="n">
                                            {maintenance.odometerKm === null
                                                ? "—"
                                                : String(maintenance.odometerKm) + " km"}
                                        </td>
                                    ) : null}
                                    {canManage ? (
                                        <td>
                                            <button
                                                type="button"
                                                className="btn sec sm"
                                                disabled={save.isPending}
                                                onClick={() => startEditing(maintenance)}
                                            >
                                                Editar
                                            </button>
                                        </td>
                                    ) : null}
                                </tr>
                            ))}
                        </tbody>
                    </table>
                    {!history.isPending && items.length === 0 ? (
                        <div className="empty">Nenhuma manutenção registrada.</div>
                    ) : null}
                    {history.data && history.data.totalPages > 1 ? (
                        <div className="alert w">
                            Exibindo as 50 manutenções mais recentes deste bem.
                        </div>
                    ) : null}
                </div>
            )}

            {canManage ? (
                <>
                    <h3>{editing ? "Editar manutenção" : "Registrar manutenção"}</h3>
                    <div className="fg">
                        <div className="fl">
                            <label htmlFor="assetMaintenanceDate">Data</label>
                            <input
                                id="assetMaintenanceDate"
                                type="date"
                                min={asset.acquisitionDate}
                                value={maintenanceDate}
                                onChange={(event) => setMaintenanceDate(event.target.value)}
                            />
                        </div>

                        <div className="fl">
                            <label htmlFor="assetMaintenanceAmount">Valor (opcional)</label>
                            <input
                                id="assetMaintenanceAmount"
                                inputMode="decimal"
                                value={amount}
                                onChange={(event) => setAmount(event.target.value)}
                                placeholder="0,00"
                            />
                        </div>

                        {isVehicle ? (
                            <div className="fl">
                                <label htmlFor="assetMaintenanceKm">Quilometragem (opcional)</label>
                                <input
                                    id="assetMaintenanceKm"
                                    inputMode="numeric"
                                    value={odometerKm}
                                    onChange={(event) => setOdometerKm(event.target.value)}
                                    placeholder="Ex.: 45000"
                                />
                            </div>
                        ) : null}

                        <div className="fl full">
                            <label htmlFor="assetMaintenanceDescription">Descrição</label>
                            <input
                                id="assetMaintenanceDescription"
                                maxLength={250}
                                value={description}
                                onChange={(event) => setDescription(event.target.value)}
                                placeholder="Ex.: revisão preventiva"
                            />
                        </div>

                        {!editing && asset.status !== "DISPOSED" ? (
                            <div className="fl full">
                                <label className="chk">
                                    <input
                                        type="checkbox"
                                        checked={markAssetInMaintenance}
                                        onChange={(event) =>
                                            setMarkAssetInMaintenance(event.target.checked)
                                        }
                                    />
                                    Marcar o bem como Em manutenção
                                </label>
                            </div>
                        ) : null}
                    </div>

                    {error ? <div className="alert e">{error}</div> : null}

                    <div className="mact">
                        {editing ? (
                            <button
                                type="button"
                                className="btn sec"
                                disabled={save.isPending}
                                onClick={resetForm}
                            >
                                Cancelar edição
                            </button>
                        ) : null}
                        <button
                            type="button"
                            className="btn"
                            disabled={save.isPending}
                            onClick={() => save.mutate()}
                        >
                            {save.isPending
                                ? "Salvando…"
                                : editing
                                    ? "Salvar manutenção"
                                    : "Registrar manutenção"}
                        </button>
                    </div>
                </>
            ) : null}

            <div className="mact">
                <button
                    type="button"
                    className="btn sec"
                    disabled={save.isPending}
                    onClick={onClose}
                >
                    Fechar
                </button>
            </div>
        </Modal>
    )
}
