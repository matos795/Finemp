/** Baixa o CSV no navegador, com BOM para o Excel reconhecer UTF-8. */
export function downloadCsv(filename: string, content: string) {
    const blob = new Blob(["﻿", content], { type: "text/csv;charset=utf-8" })
    const url = URL.createObjectURL(blob)
    const link = document.createElement("a")

    link.href = url
    link.download = filename
    document.body.appendChild(link)
    link.click()
    link.remove()
    // O navegador já copiou a referência ao iniciar o download.
    window.setTimeout(() => URL.revokeObjectURL(url), 0)
}
