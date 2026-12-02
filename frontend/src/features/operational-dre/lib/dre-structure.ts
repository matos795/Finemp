import type {
    DreLine,
    OperationalDre,
} from "../../../lib/api/presentation-client"

export type OperationalDreLine = Exclude<DreLine, "NAO">

export type OperationalDreSubtotal = keyof OperationalDre["subtotals"]

/** Linhas do protótipo (DRE_LINHAS), só rótulos. */
export const dreLineLabels: Record<OperationalDreLine, string> = {
    REC: "Receita bruta",
    DED: "(−) Deduções e impostos sobre vendas",
    CUS: "(−) Custos das mercadorias, produtos e serviços",
    DCOM: "Despesas comerciais",
    DADM: "Despesas administrativas",
    DPES: "Despesas com pessoal",
    DTRI: "Impostos e taxas",
    OUT: "Outras receitas e despesas operacionais",
    DEP: "(−) Depreciação e amortização",
    RFIN: "Receitas financeiras",
    DFIN: "Despesas financeiras",
    IR: "(−) IR e CSLL",
}

/**
 * Estrutura do protótipo (DRE_EST). Linhas, subtotais (F07), cabeçalhos
 * com soma e margens vêm prontos do demonstrativo do servidor (#666);
 * nada é calculado no frontend.
 */
export type DreStructureItem =
    | { type: "line"; line: OperationalDreLine; sub?: boolean }
    | { type: "subtotal"; label: string; subtotal: OperationalDreSubtotal }
    | { type: "group"; label: string; group: "operatingExpenses" | "financialResult" }
    | { type: "margin"; label: string; margin: "gross" | "ebitda" | "net" }

export const dreStructure: DreStructureItem[] = [
    { type: "line", line: "REC" },
    { type: "line", line: "DED" },
    { type: "subtotal", label: "= Receita líquida", subtotal: "netRevenue" },
    { type: "line", line: "CUS" },
    { type: "subtotal", label: "= Lucro bruto", subtotal: "grossProfit" },
    { type: "margin", label: "Margem bruta", margin: "gross" },
    { type: "group", label: "(−) Despesas operacionais", group: "operatingExpenses" },
    { type: "line", line: "DCOM", sub: true },
    { type: "line", line: "DADM", sub: true },
    { type: "line", line: "DPES", sub: true },
    { type: "line", line: "DTRI", sub: true },
    { type: "line", line: "OUT", sub: true },
    { type: "subtotal", label: "= EBITDA", subtotal: "ebitda" },
    { type: "margin", label: "Margem EBITDA", margin: "ebitda" },
    { type: "line", line: "DEP" },
    { type: "subtotal", label: "= Resultado operacional (EBIT)", subtotal: "ebit" },
    { type: "group", label: "Resultado financeiro", group: "financialResult" },
    { type: "line", line: "RFIN", sub: true },
    { type: "line", line: "DFIN", sub: true },
    { type: "subtotal", label: "= Resultado antes do IR e CSLL", subtotal: "profitBeforeTax" },
    { type: "line", line: "IR" },
    { type: "subtotal", label: "= Resultado líquido", subtotal: "netResult" },
    { type: "margin", label: "Margem líquida", margin: "net" },
]
