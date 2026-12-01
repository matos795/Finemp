/**
 * Rótulos de parceiro e centro dos títulos em aberto (#619). Os nomes vêm da
 * própria lista da API; nada é buscado em outro catálogo. Uma API anterior,
 * sem os campos, continua mostrando "—".
 *
 * Módulo sem dependências de runtime: é importado pelos testes node.
 */
import type { OpenTitle } from "../types/aging.types.ts"

/** Nome do grupo (Agrupar = Sim) prevalece; senão, o nome enviado com o título. */
export function openTitlePartnerLabel(
    title: Pick<OpenTitle, "partnerName">,
    groupName?: string | null,
): string | null {
    return groupName || title.partnerName || null
}

export function openTitleCenterLabel(
    title: Pick<OpenTitle, "resultCenterId" | "resultCenterCode" | "resultCenterName">,
): string | null {
    if (!title.resultCenterId) return ""
    if (title.resultCenterName) {
        return title.resultCenterCode ? `${title.resultCenterCode} — ${title.resultCenterName}` : title.resultCenterName
    }

    return null
}
