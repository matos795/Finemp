import { useState } from "react"

export interface CompanyPageState {
    companyId: string | undefined
    resetKey: string
    page: number
}

/**
 * Estado da página para a empresa e a chave atuais. Ao mudar empresa ou chave
 * (filtro, busca), o estado guardado é substituído por página 0 — assim voltar
 * ao filtro anterior não ressuscita a página antiga.
 */
export function syncCompanyPageState(
    state: CompanyPageState,
    companyId: string | undefined,
    resetKey: string,
): CompanyPageState {
    if (state.companyId === companyId && state.resetKey === resetKey) {
        return state
    }

    return { companyId, resetKey, page: 0 }
}

/**
 * Página atual (base 0) de uma listagem da empresa selecionada.
 * Volta para a primeira página quando a empresa ou a chave muda.
 */
export function useCompanyPage(
    companyId: string | undefined,
    resetKey = "",
) {
    const [state, setState] = useState<CompanyPageState>({
        companyId,
        resetKey,
        page: 0,
    })

    const synced = syncCompanyPageState(state, companyId, resetKey)

    // Ajuste de estado durante a renderização (padrão do React para
    // "estado derivado de props"): grava o reset em vez de só derivá-lo.
    if (synced !== state) {
        setState(synced)
    }

    function setPage(nextPage: number) {
        setState({
            companyId,
            resetKey,
            page: nextPage,
        })
    }

    return [synced.page, setPage] as const
}
