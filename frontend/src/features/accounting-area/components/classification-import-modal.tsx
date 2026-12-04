import { useMemo, useState } from "react"
import { FileUploadField } from "../../../components/finemp/file-upload-field"
import { Modal } from "../../../components/finemp/modal"
import { apiErrorCode, apiErrorStatus } from "../../../lib/api/api-errors"
import type { AccountingSourceOption } from "../hooks/use-accounting-sources"
import {
    confirmGestaoClassification,
    previewGestaoClassification,
    type GestaoClassificationImportReceipt,
    type GestaoClassificationImportStatus,
    type GestaoClassificationPreview,
} from "../api/classification-import-api"

interface ClassificationImportModalProps {
    companyId: string
    sources: AccountingSourceOption[]
    onClose: () => void
    onImported: (receipt: GestaoClassificationImportReceipt) => void
}

const statusLabels: Record<GestaoClassificationImportStatus, string> = {
    READY: "Classificar",
    ALREADY_MATCHED: "Já classificada igual",
    WOULD_RECLASSIFY: "Reclassificar",
    ACCOUNT_NOT_FOUND: "Conta não encontrada",
    INVALID_CLASSIFICATION: "Linha inválida",
    INACTIVE_CLASSIFICATION: "Classificação DRE desativada",
    CONFLICTING_DUPLICATE: "Duplicidade conflitante",
    AMBIGUOUS_ACCOUNT_KEY: "Conta ambígua na fonte",
}

function errorMessage(error: unknown) {
    switch (apiErrorCode(error)) {
        case "INVALID_FILE":
            return "O arquivo não é um Excel .xlsx/.xlsm válido para este importador."
        case "INVALID_LAYOUT":
            return "A aba Plano precisa conter N_CONTARESUMIDA, DRE, DRE ABERTA e EBITDA."
        case "RESOURCE_LIMIT":
            return "O arquivo excede os limites seguros de tamanho ou quantidade de linhas."
        case "SOURCE_NOT_AVAILABLE":
            return "A fonte Questor selecionada não está disponível para esta empresa."
        case "PREVIEW_FILE_MISMATCH":
            return "O arquivo mudou depois da pré-visualização. Pré-visualize novamente."
        case "PREVIEW_CHANGED":
            return "As classificações mudaram desde o preview. Atualize a pré-visualização."
        case "BLOCKING_ISSUES":
            return "Existem conflitos no arquivo que precisam ser corrigidos antes de confirmar."
        case "RECLASSIFICATION_CONFIRMATION_REQUIRED":
            return "Marque a confirmação de reclassificação antes de aplicar."
    }

    if (apiErrorStatus(error) === 403) {
        return "Você não tem permissão para importar classificações nesta empresa."
    }
    return "Não foi possível processar a classificação do Gestão."
}

export function ClassificationImportModal({
    companyId,
    sources,
    onClose,
    onImported,
}: ClassificationImportModalProps) {
    const [sourceId, setSourceId] = useState(sources[0]?.id ?? "")
    const [file, setFile] = useState<File | null>(null)
    const [preview, setPreview] = useState<GestaoClassificationPreview | null>(null)
    const [allowReclassification, setAllowReclassification] = useState(false)
    const [busy, setBusy] = useState<"preview" | "confirm" | null>(null)
    const [error, setError] = useState("")

    const effectiveSourceId =
        sources.some((source) => source.id === sourceId)
            ? sourceId
            : sources[0]?.id ?? ""

    const blocking = (preview?.blockingIssueCount ?? 0) > 0
    const needsReclassificationConsent = (preview?.wouldReclassifyCount ?? 0) > 0
    const canConfirm =
        Boolean(preview && file) &&
        !blocking &&
        (!needsReclassificationConsent || allowReclassification) &&
        busy === null

    const displayedRows = useMemo(() => preview?.rows ?? [], [preview])

    function resetPreview() {
        setPreview(null)
        setAllowReclassification(false)
        setError("")
    }

    async function runPreview() {
        if (!effectiveSourceId || !file || busy) return
        setBusy("preview")
        setError("")
        try {
            setPreview(await previewGestaoClassification(companyId, effectiveSourceId, file))
        } catch (caught) {
            setPreview(null)
            setError(errorMessage(caught))
        } finally {
            setBusy(null)
        }
    }

    async function runConfirm() {
        if (!effectiveSourceId || !file || !preview || !canConfirm) return
        setBusy("confirm")
        setError("")
        try {
            onImported(
                await confirmGestaoClassification(
                    companyId,
                    effectiveSourceId,
                    file,
                    preview,
                    allowReclassification,
                ),
            )
        } catch (caught) {
            setError(errorMessage(caught))
        } finally {
            setBusy(null)
        }
    }

    return (
        <Modal width={980} labelledBy="classificationImportTitle" onClose={busy ? undefined : onClose}>
            <h2 id="classificationImportTitle">Importar classificação do Gestão</h2>
            <p className="help">
                Perfil GESTAO_PLANOQ_V1. O FINEMP lê somente a aba Plano e usa
                N_CONTARESUMIDA para localizar a conta dentro da fonte Questor selecionada.
                O arquivo não substitui lançamentos nem escreve no Questor.
            </p>

            {sources.length === 0 ? (
                <div className="alert e">Nenhuma fonte Questor disponível para esta empresa.</div>
            ) : (
                <div className="fg">
                    <div className="fl">
                        <label htmlFor="gestaoImportSource">Fonte contábil</label>
                        <select
                            id="gestaoImportSource"
                            value={effectiveSourceId}
                            disabled={busy !== null}
                            onChange={(event) => {
                                setSourceId(event.target.value)
                                resetPreview()
                            }}
                        >
                            {sources.map((source) => (
                                <option key={source.id} value={source.id}>
                                    {source.label}
                                </option>
                            ))}
                        </select>
                    </div>
                    <FileUploadField
                        id="gestaoImportFile"
                        label="Arquivo Gestão / Base Fechamento"
                        help="Excel .xlsx ou .xlsm · aba Plano com N_CONTARESUMIDA, DRE, DRE ABERTA e EBITDA"
                        accept=".xlsx,.xlsm,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet,application/vnd.ms-excel.sheet.macroEnabled.12"
                        file={file}
                        disabled={busy !== null}
                        onFileChange={(nextFile) => {
                            setFile(nextFile)
                            resetPreview()
                        }}
                    />
                </div>
            )}

            <div className="ma">
                <button type="button" className="btn sec" disabled={busy !== null} onClick={onClose}>
                    Fechar
                </button>
                <button
                    type="button"
                    className="btn"
                    disabled={!effectiveSourceId || !file || busy !== null}
                    onClick={() => void runPreview()}
                >
                    {busy === "preview" ? "Analisando…" : "Pré-visualizar"}
                </button>
            </div>

            {error ? <div className="alert e">{error}</div> : null}

            {preview ? (
                <>
                    <div className="cards" style={{ marginTop: 14 }}>
                        <div className="card">
                            <span className="lab">Classificar</span>
                            <span className="val">{preview.readyCount}</span>
                        </div>
                        <div className="card">
                            <span className="lab">Já iguais</span>
                            <span className="val">{preview.alreadyMatchedCount}</span>
                        </div>
                        <div className="card">
                            <span className="lab">Reclassificar</span>
                            <span className="val">{preview.wouldReclassifyCount}</span>
                        </div>
                        <div className="card">
                            <span className="lab">Não encontradas</span>
                            <span className="val">{preview.accountNotFoundCount}</span>
                        </div>
                        <div className="card">
                            <span className="lab">Novas linhas DRE</span>
                            <span className="val">{preview.newCatalogEntryCount}</span>
                        </div>
                        <div className="card">
                            <span className="lab">Conflitos</span>
                            <span className="val">{preview.blockingIssueCount}</span>
                        </div>
                    </div>

                    <p className="help">
                        {preview.totalRows} linhas lidas · {preview.uniqueMappings} mapeamentos únicos
                        {preview.duplicateRowsIgnored > 0
                            ? ` · ${preview.duplicateRowsIgnored} duplicata(s) idêntica(s) ignorada(s)`
                            : ""}
                    </p>

                    {blocking ? (
                        <div className="alert e">
                            A confirmação está bloqueada porque há linha inválida, classificação DRE desativada,
                            duplicidade conflitante ou chave ambígua dentro da fonte selecionada.
                        </div>
                    ) : null}

                    {needsReclassificationConsent ? (
                        <label className="check" style={{ margin: "12px 0", display: "flex", gap: 8 }}>
                            <input
                                type="checkbox"
                                checked={allowReclassification}
                                disabled={busy !== null}
                                onChange={(event) => setAllowReclassification(event.target.checked)}
                            />
                            <span>
                                <b>Permitir reclassificação</b> das {preview.wouldReclassifyCount} conta(s)
                                que hoje estão em outro trio DRE.
                            </span>
                        </label>
                    ) : null}

                    <div className="tblwrap" style={{ maxHeight: 360, overflow: "auto" }}>
                        <table>
                            <thead>
                                <tr>
                                    <th>Linha</th>
                                    <th>Conta</th>
                                    <th>Descrição</th>
                                    <th>Destino no arquivo</th>
                                    <th>Situação</th>
                                </tr>
                            </thead>
                            <tbody>
                                {displayedRows.map((row) => (
                                    <tr key={`${row.sourceRow}:${row.accountKey}`}>
                                        <td>{row.sourceRow}</td>
                                        <td className="mono">{row.accountKey || "—"}</td>
                                        <td>{row.accountDescription ?? "—"}</td>
                                        <td>
                                            {row.targetDreClassification
                                                ? `${row.targetDreClassification} › ${row.targetDreOpenClassification} › ${row.targetEbitdaClassification}`
                                                : "—"}
                                            {row.newCatalogEntry ? <span className="badge"> nova linha DRE</span> : null}
                                        </td>
                                        <td>{statusLabels[row.status]}</td>
                                    </tr>
                                ))}
                            </tbody>
                        </table>
                    </div>

                    {preview.uniqueMappings > preview.rows.length ? (
                        <p className="help">
                            Mostrando as primeiras {preview.rows.length} linhas do preview; os totais acima consideram
                            o arquivo completo.
                        </p>
                    ) : null}

                    <div className="ma">
                        <button
                            type="button"
                            className="btn"
                            disabled={!canConfirm}
                            onClick={() => void runConfirm()}
                        >
                            {busy === "confirm" ? "Aplicando…" : "Confirmar importação"}
                        </button>
                    </div>
                </>
            ) : null}
        </Modal>
    )
}
