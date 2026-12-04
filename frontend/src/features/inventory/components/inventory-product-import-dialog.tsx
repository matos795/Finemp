import { useRef, useState } from "react"
import { useMutation, useQueryClient } from "@tanstack/react-query"
import { Modal } from "../../../components/finemp/modal"
import { useToast } from "../../../components/finemp/toast-context"
import {
    applyInventoryProductImport,
    previewInventoryProductImport,
} from "../api/inventory-products-api"
import {
    downloadInventoryProductImportTemplate,
    parseInventoryProductImportCsv,
} from "../lib/inventory-product-import"
import type {
    InventoryProductImportPreview,
    InventoryProductImportRow,
    InventoryProductImportStatus,
} from "../types/inventory-product-import.types"
import { inventoryAdjustmentInvalidationKeys } from "../lib/inventory-adjustment-form"

const statusLabel: Record<InventoryProductImportStatus, string> = {
    READY: "Pronto",
    ALREADY_EXISTS: "Já cadastrado",
    CONFLICTING_DUPLICATE: "SKU duplicado no arquivo",
    INVALID_ROW: "Linha inválida",
}

export function InventoryProductImportDialog({
    companyId,
    onClose,
}: {
    companyId: string
    onClose: () => void
}) {
    const queryClient = useQueryClient()
    const toast = useToast()
    const [rows, setRows] = useState<InventoryProductImportRow[]>([])
    const [preview, setPreview] = useState<InventoryProductImportPreview | null>(null)
    const [previewGeneration, setPreviewGeneration] = useState<number | null>(null)
    const [selectedGeneration, setSelectedGeneration] = useState(0)
    const generationRef = useRef(0)
    const [fileName, setFileName] = useState("")
    const [parseError, setParseError] = useState<string | null>(null)

    const previewMutation = useMutation({
        mutationFn: async ({
            values,
            generation,
        }: {
            values: InventoryProductImportRow[]
            generation: number
        }) => ({
            generation,
            preview: await previewInventoryProductImport(companyId, values),
        }),
        onSuccess: (result) => {
            if (result.generation !== generationRef.current) return
            setPreview(result.preview)
            setPreviewGeneration(result.generation)
        },
    })

    const applyMutation = useMutation({
        mutationFn: () => applyInventoryProductImport(companyId, rows),
        onSuccess: async (result) => {
            await Promise.all([
                queryClient.invalidateQueries({
                    queryKey: ["inventory-products", companyId],
                }),
                ...inventoryAdjustmentInvalidationKeys(companyId).map((queryKey) =>
                    queryClient.invalidateQueries({ queryKey }),
                ),
            ])
            toast(
                result.created
                    ? `${result.created} produto(s) importado(s). ${result.alreadyExists} já existia(m).`
                    : `Nenhum produto novo. ${result.alreadyExists} já existia(m).`,
            )
            onClose()
        },
    })

    async function read(file: File | undefined) {
        if (!file) return
        const generation = generationRef.current + 1
        generationRef.current = generation
        setSelectedGeneration(generation)
        setRows([])
        setPreview(null)
        setPreviewGeneration(null)
        setParseError(null)
        setFileName(file.name)

        try {
            const parsed = parseInventoryProductImportCsv(await file.text())
            if (!parsed.length) throw new Error("O arquivo não possui linhas para importar.")
            if (generation !== generationRef.current) return
            setRows(parsed)
            previewMutation.mutate({ values: parsed, generation })
        } catch (error) {
            setParseError(
                error instanceof Error
                    ? error.message
                    : "Não foi possível ler o arquivo.",
            )
        }
    }

    const canApply =
        preview !== null &&
        previewGeneration === selectedGeneration &&
        preview.invalid === 0 &&
        preview.ready > 0 &&
        !applyMutation.isPending

    return (
        <Modal
            width={940}
            labelledBy="inventory-product-import-title"
            onClose={applyMutation.isPending ? undefined : onClose}
        >
            <h2 id="inventory-product-import-title">Importar produtos de estoque</h2>
            <div className="mut" style={{ marginBottom: 12 }}>
                Template FINEMP · criação somente · SKU existente nunca é sobrescrito
            </div>

            <div className="filters">
                <div className="f">
                    <label>&nbsp;</label>
                    <button
                        type="button"
                        className="btn sec"
                        onClick={downloadInventoryProductImportTemplate}
                    >
                        Baixar template CSV
                    </button>
                </div>
                <div className="f">
                    <label htmlFor="inventoryProductImportFile">Arquivo preenchido</label>
                    <input
                        id="inventoryProductImportFile"
                        type="file"
                        accept=".csv,text/csv"
                        disabled={applyMutation.isPending}
                        onChange={(event) => void read(event.target.files?.[0])}
                    />
                </div>
            </div>

            <p className="help">
                SKU é obrigatório somente nesta importação. Saldo inicial é opcional;
                quando usado, preencha quantidade, custo unitário e data. Valores
                permanecem decimais exatos e são validados novamente pelo backend.
            </p>

            {fileName ? <div className="mut">Arquivo: {fileName}</div> : null}
            {parseError ? <div className="alert e">{parseError}</div> : null}
            {previewMutation.isError ? (
                <div className="alert e">
                    Não foi possível validar o arquivo. Confira as linhas e tente novamente.
                </div>
            ) : null}

            {preview ? (
                <>
                    <div className="cards" style={{ marginTop: 14 }}>
                        <Metric label="Prontos" value={preview.ready} />
                        <Metric label="Já cadastrados" value={preview.alreadyExists} />
                        <Metric label="Com problema" value={preview.invalid} />
                    </div>
                    <div className="tblwrap" style={{ maxHeight: 360, overflow: "auto" }}>
                        <table>
                            <thead>
                                <tr>
                                    <th>Linha</th>
                                    <th>SKU</th>
                                    <th>Produto</th>
                                    <th>Situação</th>
                                </tr>
                            </thead>
                            <tbody>
                                {preview.rows.map((row) => (
                                    <tr key={row.rowNumber}>
                                        <td>{row.rowNumber}</td>
                                        <td className="mono">{row.sku || "—"}</td>
                                        <td>{row.description || "—"}</td>
                                        <td>{statusLabel[row.status]}</td>
                                    </tr>
                                ))}
                            </tbody>
                        </table>
                    </div>
                    {preview.invalid > 0 ? (
                        <div className="alert e">
                            Corrija as linhas inválidas ou os SKUs duplicados antes de importar.
                        </div>
                    ) : preview.ready === 0 ? (
                        <div className="alert">Não há produtos novos para importar.</div>
                    ) : null}
                </>
            ) : null}

            {applyMutation.isError ? (
                <div className="alert e">
                    A importação foi revalidada pelo backend e não pôde ser aplicada.
                </div>
            ) : null}

            <div className="mact">
                <button
                    type="button"
                    className="btn sec"
                    disabled={applyMutation.isPending}
                    onClick={onClose}
                >
                    Cancelar
                </button>
                <button
                    type="button"
                    className="btn"
                    disabled={!canApply}
                    onClick={() => applyMutation.mutate()}
                >
                    {applyMutation.isPending
                        ? "Importando…"
                        : `Importar ${preview?.ready ?? 0} produto(s)`}
                </button>
            </div>
        </Modal>
    )
}

function Metric({ label, value }: { label: string; value: number }) {
    return (
        <div className="card">
            <div className="lb">{label}</div>
            <div className="vl">{value}</div>
        </div>
    )
}
