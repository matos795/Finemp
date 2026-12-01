import { useEffect, useRef } from "react"

interface FileUploadFieldProps {
    id: string
    label: string
    help?: string
    accept?: string
    file: File | null
    disabled?: boolean
    onFileChange: (file: File | null) => void
}

export function FileUploadField({
    id,
    label,
    help,
    accept,
    file,
    disabled = false,
    onFileChange,
}: FileUploadFieldProps) {
    const inputRef = useRef<HTMLInputElement>(null)

    useEffect(() => {
        if (!file && inputRef.current) {
            inputRef.current.value = ""
        }
    }, [file])

    function clearFile() {
        if (disabled) return
        if (inputRef.current) inputRef.current.value = ""
        onFileChange(null)
    }

    return (
        <div className="fl file-upload-field">
            <span className="file-upload-label">{label}</span>
            <input
                ref={inputRef}
                id={id}
                className="file-upload-input"
                type="file"
                accept={accept}
                disabled={disabled}
                onChange={(event) => onFileChange(event.target.files?.[0] ?? null)}
            />
            <label
                htmlFor={id}
                className={`file-upload-box${disabled ? " disabled" : ""}`}
                aria-disabled={disabled}
            >
                <span className="file-upload-icon" aria-hidden="true">↑</span>
                <span className="file-upload-copy">
                    <b>{file ? "Arquivo selecionado" : "Selecione o arquivo"}</b>
                    <span>{file?.name ?? help ?? "Clique nesta área para escolher um arquivo."}</span>
                </span>
                <span className="file-upload-action">{file ? "Trocar arquivo" : "Selecionar arquivo"}</span>
            </label>
            {file ? (
                <button
                    type="button"
                    className="file-upload-remove"
                    disabled={disabled}
                    onClick={clearFile}
                >
                    Remover arquivo
                </button>
            ) : help ? (
                <span className="file-upload-help">{help}</span>
            ) : null}
        </div>
    )
}
