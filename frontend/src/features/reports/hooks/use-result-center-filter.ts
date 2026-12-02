import { useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { listAllResultCenters } from "../../financial-entries/api/financial-catalogs-api"

/**
 * Filtro "Centro de resultado" dos relatórios (#674). A escolha vale só para a
 * empresa em que foi feita: em outra empresa volta a "Todos", sem enviar o
 * centro anterior. O servidor inclui os subcentros.
 */
export function useResultCenterFilter(companyId: string | undefined) {
    const [choice, setChoice] = useState<{ companyId: string | undefined, id: string }>({ companyId: undefined, id: "" })
    const center = choice.companyId === companyId ? choice.id : ""

    const centers = useQuery({
        queryKey: ["companies", companyId, "result-centers", "all"],
        queryFn: () => listAllResultCenters(companyId!),
        enabled: Boolean(companyId),
    })

    return {
        center,
        setCenter: (id: string) => setChoice({ companyId, id }),
        centers,
    }
}
