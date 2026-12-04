import { useRef, useState } from "react"
import { useMutation, useQueryClient } from "@tanstack/react-query"
import {
    applyResultCenterImport,
    previewResultCenterImport,
    type ResultCenterImportPreview,
    type ResultCenterImportRow,
    type ResultCenterImportStatus,
} from "../api/result-center-api"
import {
    downloadResultCenterImportTemplate,
    parseResultCenterImportCsv,
} from "../lib/result-center-import"

const statusLabel: Record<ResultCenterImportStatus, string> = {
    READY: "Pronto",
    ALREADY_EXISTS: "Já cadastrado",
    INVALID_ROW: "Linha inválida",
    DUPLICATE_CODE: "Código duplicado",
    PARENT_NOT_READY: "Pai ainda não disponível",
}

export function ResultCenterImportDialog({
    companyId,
    onClose,
    onSuccess,
}: {
    companyId: string
    onClose: () => void
    onSuccess: (message: string) => void
}) {
    const queryClient = useQueryClient()
    const [rows, setRows] = useState<ResultCenterImportRow[]>([])
    const [preview, setPreview] = useState<ResultCenterImportPreview | null>(null)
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
            values: ResultCenterImportRow[]
            generation: number
        }) => ({
            generation,
            preview: await previewResultCenterImport(companyId, values),
        }),
        onSuccess: (result) => {
            if (result.generation !== generationRef.current) return
            setPreview(result.preview)
            setPreviewGeneration(result.generation)
        },
    })

    const applyMutation = useMutation({
        mutationFn: () => applyResultCenterImport(companyId, rows),
        onSuccess: (result) => {
            void queryClient.invalidateQueries({
                queryKey: ["result-centers", companyId],
            })
            onSuccess(
                `${result.created} centro(s) criado(s). ${result.alreadyExists} já existia(m).`,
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
            const parsed = parseResultCenterImportCsv(await file.text())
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
        <div className="modal">
            <div className="box" style={{ width: "min(860px, 96vw)" }}>
                <div className="modalhead">
                    <div>
                        <h2>Importar centros de resultado</h2>
                        <div className="mut">
                            A ordem importa: cadastre o pai antes dos subcentros.
                        </div>
                    </div>
                    <button type="button" className="btn sec sm" onClick={onClose}>✕</button>
                </div>

                <div className="filters">
                    <div className="f">
                        <label>&nbsp;</label>
                        <button
                            type="button"
                            className="btn sec"
                            onClick={downloadResultCenterImportTemplate}
                        >
                            Baixar template CSV
                        </button>
                    </div>
                    <div className="f">
                        <label htmlFor="resultCenterImportFile">Arquivo preenchido</label>
                        <input
                            id="resultCenterImportFile"
                            type="file"
                            accept=".csv,text/csv"
                            onChange={(event) => void read(event.target.files?.[0])}
                        />
                    </div>
                </div>

                <p className="help">
                    Use GROUP para agrupadores e ANALYTICAL para centros que recebem lançamentos.
                    Código já existente é ignorado e nunca é sobrescrito.
                </p>

                {fileName ? <div className="mut">Arquivo: {fileName}</div> : null}
                {parseError ? <div className="alert e">{parseError}</div> : null}
                {previewMutation.isError ? (
                    <div className="alert e">Não foi possível validar o arquivo.</div>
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
                                        <th>Código</th>
                                        <th>Nome</th>
                                        <th>Situação</th>
                                    </tr>
                                </thead>
                                <tbody>
                                    {preview.rows.map((row) => (
                                        <tr key={row.rowNumber}>
                                            <td>{row.rowNumber}</td>
                                            <td>{row.code || "—"}</td>
                                            <td>{row.name || "—"}</td>
                                            <td>{statusLabel[row.status]}</td>
                                        </tr>
                                    ))}
                                </tbody>
                            </table>
                        </div>
                        {preview.invalid > 0 ? (
                            <div className="alert e">
                                Corrija a ordem, os códigos ou as linhas inválidas antes de importar.
                            </div>
                        ) : null}
                    </>
                ) : null}

                {applyMutation.isError ? (
                    <div className="alert e">
                        O lote foi recusado na revalidação e não foi aplicado.
                    </div>
                ) : null}

                <div className="modalfoot">
                    <button type="button" className="btn sec" onClick={onClose}>Cancelar</button>
                    <button
                        type="button"
                        className="btn"
                        disabled={!canApply}
                        onClick={() => applyMutation.mutate()}
                    >
                        {applyMutation.isPending
                            ? "Importando…"
                            : `Importar ${preview?.ready ?? 0} centro(s)`}
                    </button>
                </div>
            </div>
        </div>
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
