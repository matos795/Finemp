import { useRef, useState } from "react"
import { useMutation, useQueryClient } from "@tanstack/react-query"
import { useToast } from "../../../components/finemp/toast-context"
import {
    applyBusinessPartnerImport,
    previewBusinessPartnerImport,
} from "../api/business-partners-api"
import {
    downloadBusinessPartnerImportTemplate,
    parseBusinessPartnerImportCsv,
} from "../lib/business-partner-import"
import type {
    BusinessPartnerImportPreview,
    BusinessPartnerImportRow,
    BusinessPartnerImportStatus,
} from "../types/business-partner-import.types"

const statusLabels: Record<BusinessPartnerImportStatus, string> = {
    READY: "Pronto",
    ALREADY_EXISTS: "Já cadastrado",
    INVALID_DOCUMENT: "Documento inválido",
    INVALID_ROW: "Linha inválida",
    CONFLICTING_DUPLICATE: "Duplicado no arquivo",
}

export function BusinessPartnerImportDialog({
    companyId,
    onClose,
}: {
    companyId: string
    onClose: () => void
}) {
    const queryClient = useQueryClient()
    const toast = useToast()
    const [rows, setRows] = useState<BusinessPartnerImportRow[]>([])
    const [preview, setPreview] = useState<BusinessPartnerImportPreview | null>(null)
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
            values: BusinessPartnerImportRow[]
            generation: number
        }) => ({
            generation,
            preview: await previewBusinessPartnerImport(companyId, values),
        }),
        onSuccess: (result) => {
            if (result.generation !== generationRef.current) return
            setPreview(result.preview)
            setPreviewGeneration(result.generation)
        },
    })

    const applyMutation = useMutation({
        mutationFn: () => applyBusinessPartnerImport(companyId, rows),
        onSuccess: (result) => {
            void queryClient.invalidateQueries({
                queryKey: ["companies", companyId, "business-partners"],
            })
            toast(
                result.created
                    ? `${result.created} cadastro(s) importado(s). ${result.alreadyExists} já existia(m).`
                    : `Nenhum cadastro novo. ${result.alreadyExists} já existia(m).`,
            )
            onClose()
        },
    })

    async function readFile(file: File | undefined) {
        if (!file) return
        const generation = generationRef.current + 1
        generationRef.current = generation
        setSelectedGeneration(generation)
        setParseError(null)
        setPreview(null)
        setPreviewGeneration(null)
        setRows([])
        setFileName(file.name)

        try {
            const parsed = parseBusinessPartnerImportCsv(await file.text())
            if (!parsed.length) {
                throw new Error("O arquivo não possui linhas para importar.")
            }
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
        <div className="modal">
            <div className="box" style={{ width: "min(920px, 96vw)" }}>
                <div className="modalhead">
                    <div>
                        <h2>Importar clientes e fornecedores</h2>
                        <div className="mut">
                            Template FINEMP · criação somente · nenhum cadastro existente é sobrescrito
                        </div>
                    </div>
                    <button type="button" className="btn sec sm" onClick={onClose}>
                        ✕
                    </button>
                </div>

                <div className="filters">
                    <div className="f">
                        <label>&nbsp;</label>
                        <button
                            type="button"
                            className="btn sec"
                            onClick={downloadBusinessPartnerImportTemplate}
                        >
                            Baixar template CSV
                        </button>
                    </div>
                    <div className="f">
                        <label htmlFor="partnerImportFile">Arquivo preenchido</label>
                        <input
                            id="partnerImportFile"
                            type="file"
                            accept=".csv,text/csv"
                            onChange={(event) => void readFile(event.target.files?.[0])}
                        />
                    </div>
                </div>

                <p className="help">
                    Use o template sem renomear as colunas. Documento já cadastrado aparece
                    como “Já cadastrado” e será ignorado. O FINEMP valida novamente tudo
                    antes de gravar.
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
                            <ImportMetric label="Prontos" value={preview.ready} />
                            <ImportMetric label="Já cadastrados" value={preview.alreadyExists} />
                            <ImportMetric label="Com problema" value={preview.invalid} />
                        </div>

                        <div className="tblwrap" style={{ maxHeight: 360, overflow: "auto" }}>
                            <table>
                                <thead>
                                    <tr>
                                        <th>Linha</th>
                                        <th>Nome</th>
                                        <th>Situação</th>
                                    </tr>
                                </thead>
                                <tbody>
                                    {preview.rows.map((row) => (
                                        <tr key={row.rowNumber}>
                                            <td>{row.rowNumber}</td>
                                            <td>{row.name || "—"}</td>
                                            <td>{statusLabels[row.status]}</td>
                                        </tr>
                                    ))}
                                </tbody>
                            </table>
                        </div>

                        {preview.invalid > 0 ? (
                            <div className="alert e">
                                Corrija as linhas com problema antes de aplicar a importação.
                            </div>
                        ) : preview.ready === 0 ? (
                            <div className="alert">
                                Não há cadastros novos para importar.
                            </div>
                        ) : null}
                    </>
                ) : null}

                {applyMutation.isError ? (
                    <div className="alert e">
                        A importação não foi aplicada. O backend revalidou o lote e recusou
                        a operação; nenhum lote parcialmente inválido deve ser gravado.
                    </div>
                ) : null}

                <div className="modalfoot">
                    <button type="button" className="btn sec" onClick={onClose}>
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
                            : `Importar ${preview?.ready ?? 0} cadastro(s)`}
                    </button>
                </div>
            </div>
        </div>
    )
}

function ImportMetric({ label, value }: { label: string; value: number }) {
    return (
        <div className="card">
            <div className="lb">{label}</div>
            <div className="vl">{value}</div>
        </div>
    )
}
