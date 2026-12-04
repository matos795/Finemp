import { useQuery } from "@tanstack/react-query"
import { useNavigate } from "react-router"
import { Panel } from "../../../components/finemp/panel"
import { useCompanyAccess } from "../../companies/company-access-context"
import {
    useAccountingPortfolio,
    useOrganizationAccess,
} from "../../accounting-area/hooks/use-accounting-area-queries"
import {
    canEnterAccountingArea,
    selectionForCompany,
} from "../../accounting-area/lib/accounting-access"
import type { CompanyPermission } from "../../auth/types/auth.types"
import {
    getCompanyImplementationSignals,
    type ImplementationSignalState,
} from "../api/implementation-signals-api"

type ImportState = "IMPORTABLE" | "SYNCED" | "MANUAL" | "PARTIAL" | "VALIDATING"

interface ImportCapability {
    title: string
    state: ImportState
    description: string
    route?: string
    permissions?: CompanyPermission[]
    action?: string
    accountingArea?: boolean
}

const stateLabels: Record<ImportState, string> = {
    IMPORTABLE: "Importável",
    SYNCED: "Sincronizado",
    MANUAL: "Cadastro manual",
    PARTIAL: "Parcial",
    VALIDATING: "Em validação",
}

const capabilities: ImportCapability[] = [
    {
        title: "Clientes e fornecedores",
        state: "IMPORTABLE",
        description:
            "Template CSV FINEMP com preview. Novos cadastros são criados e documentos já existentes não são sobrescritos.",
        route: "/business-partners",
        permissions: ["BUSINESS_PARTNER_VIEW", "BUSINESS_PARTNER_MANAGE"],
        action: "Abrir clientes e fornecedores",
    },
    {
        title: "Centros de resultado",
        state: "IMPORTABLE",
        description:
            "Template CSV FINEMP com preview. A hierarquia é preservada: o pai precisa existir ou aparecer antes do filho.",
        route: "/result-centers",
        permissions: ["RESULT_CENTER_VIEW", "RESULT_CENTER_MANAGE"],
        action: "Abrir centros de resultado",
    },
    {
        title: "Classificação Gestão / PlanoQ",
        accountingArea: true,
        state: "IMPORTABLE",
        description:
            "Fluxo contábil com preview e matching das contas para a classificação gerencial.",
        route: "/contabilidade/central-de-fechamento/qualidade/de-para",
        permissions: ["ACCOUNT_CLASSIFICATION_VIEW", "ACCOUNT_CLASSIFICATION_MANAGE"],
        action: "Abrir De-Para",
    },
    {
        title: "Razão analítico por arquivo",
        accountingArea: true,
        state: "IMPORTABLE",
        description:
            "Para empresas fora do Questor: importar Razão por arquivo, pré-visualizar e acompanhar o histórico.",
        route: "/contabilidade/central-de-fechamento/base-contabil/importar-razao",
        permissions: ["ACCOUNTING_IMPORT_MANAGE"],
        action: "Abrir importação do Razão",
    },
    {
        title: "Questor / Connector",
        accountingArea: true,
        state: "SYNCED",
        description:
            "A base contábil é lida da fonte externa em modo somente leitura e publicada no FINEMP pelas sincronizações.",
        route: "/contabilidade/central-de-fechamento/base-contabil/sincronizacoes",
        permissions: ["QUESTOR_SYNC"],
        action: "Abrir sincronizações",
    },
    {
        title: "Contas financeiras",
        state: "MANUAL",
        description:
            "Cadastro manual por enquanto. Não existe identidade idempotente segura para reimportar uma conta sem risco de duplicar saldo inicial.",
        route: "/bank-accounts",
        permissions: ["BANK_ACCOUNT_VIEW", "BANK_ACCOUNT_MANAGE"],
        action: "Abrir contas bancárias",
    },
    {
        title: "Categorias financeiras",
        state: "MANUAL",
        description:
            "Use o plano padrão FINEMP ou mantenha a estrutura pela tela. Não há importador genérico porque classificação e hierarquia têm regras próprias.",
        route: "/financial-categories",
        permissions: [
            "FINANCIAL_CATEGORY_VIEW",
            "FINANCIAL_CATEGORY_STRUCTURE_MANAGE",
            "FINANCIAL_CATEGORY_MANAGE",
        ],
        action: "Abrir categorias financeiras",
    },
    {
        title: "Produtos de estoque",
        state: "IMPORTABLE",
        description:
            "Template CSV FINEMP com preview. Produtos são criados por SKU e podem trazer saldo inicial; SKU já cadastrado não é sobrescrito. NF-e/XML continua fora deste fluxo.",
        route: "/inventory/products",
        permissions: ["INVENTORY_VIEW", "INVENTORY_MANAGE"],
        action: "Abrir produtos e saldos",
    },
    {
        title: "Bens patrimoniais",
        state: "IMPORTABLE",
        description:
            "Template CSV FINEMP com preview. Bens são criados por plaqueta; plaqueta já cadastrada não é sobrescrita. Fornecedor e centro de resultado são ajustados depois pela tela.",
        route: "/assets",
        permissions: ["ASSET_VIEW", "ASSET_MANAGE"],
        action: "Abrir bens",
    },
]

const implementationStateLabel: Record<ImplementationSignalState, string> = {
    AVAILABLE: "Disponível",
    NONE: "Ainda não cadastrado",
    NO_ACCESS: "Sem acesso para avaliar",
}

export function ImportCenterPage() {
    const navigate = useNavigate()
    const { user, selectedCompany, hasPermission } = useCompanyAccess()
    const organizationAccess = useOrganizationAccess()
    const canEnterAccounting = canEnterAccountingArea(organizationAccess.data)
    const accountingPortfolio = useAccountingPortfolio(canEnterAccounting)
    const accountingSelection = selectionForCompany(
        accountingPortfolio.data,
        selectedCompany?.id,
    )
    const implementationSignals = useQuery({
        queryKey: ["implementation-signals", user.id, selectedCompany?.id ?? null],
        queryFn: () => getCompanyImplementationSignals(selectedCompany!.id),
        enabled: Boolean(selectedCompany),
        retry: false,
    })

    const implementationItems = implementationSignals.data
        ? [
              {
                  label: "Contas financeiras",
                  state: implementationSignals.data.bankAccounts,
                  use: "Obrigatório para Financeiro",
              },
              {
                  label: "Categorias financeiras",
                  state: implementationSignals.data.financialCategories,
                  use: "Obrigatório para Financeiro",
              },
              {
                  label: "Centros de resultado",
                  state: implementationSignals.data.resultCenters,
                  use: "Quando aplicável",
              },
              {
                  label: "Produtos de estoque",
                  state: implementationSignals.data.inventoryProducts,
                  use: "Quando aplicável",
              },
              {
                  label: "Bens patrimoniais",
                  state: implementationSignals.data.assets,
                  use: "Quando aplicável",
              },
          ]
        : []

    return (
        <>
            <Panel
                title="Central de importação e migração"
                help="Esta tela não cria um importador genérico. Cada domínio continua usando sua validação e sua política de duplicidade próprias."
            >
                <p>
                    Use esta central para saber o que pode ser importado, o que vem do
                    Connector e o que ainda precisa de cadastro manual.
                </p>
                {!selectedCompany ? (
                    <div className="alert i">
                        Selecione uma empresa para abrir os fluxos de cadastro e importação.
                    </div>
                ) : null}
            </Panel>

            <Panel
                title="Sinais de implantação"
                help="São fatos da empresa, não um status universal de pronta ou não pronta."
            >
                <p>
                    Contas e categorias são necessárias para operar o Financeiro. Os demais módulos
                    só precisam ser configurados quando fizerem parte da operação da empresa.
                </p>
                {implementationSignals.isPending && selectedCompany ? (
                    <div className="empty">Conferindo cadastros…</div>
                ) : null}
                {implementationSignals.isError && selectedCompany ? (
                    <div className="alert e">Não foi possível conferir os sinais de implantação.</div>
                ) : null}
                {implementationItems.length > 0 ? (
                    <div className="tbl-wrap">
                        <table>
                            <thead>
                                <tr>
                                    <th>Cadastro</th>
                                    <th>Situação</th>
                                    <th>Uso</th>
                                </tr>
                            </thead>
                            <tbody>
                                {implementationItems.map((item) => (
                                    <tr key={item.label}>
                                        <td><b>{item.label}</b></td>
                                        <td><span className="tag">{implementationStateLabel[item.state]}</span></td>
                                        <td>{item.use}</td>
                                    </tr>
                                ))}
                            </tbody>
                        </table>
                    </div>
                ) : null}
            </Panel>

            <div
                style={{
                    display: "grid",
                    gridTemplateColumns: "repeat(auto-fit, minmax(280px, 1fr))",
                    gap: 12,
                }}
            >
                {capabilities.map((item) => {
                    const allowed =
                        !item.permissions ||
                        item.permissions.some((permission) => hasPermission(permission))
                    const accountingAllowed =
                        !item.accountingArea || accountingSelection !== null
                    const canOpen = Boolean(
                        selectedCompany &&
                            item.route &&
                            allowed &&
                            accountingAllowed,
                    )
                    const route =
                        item.accountingArea && accountingSelection && item.route
                            ? item.route +
                              "?companyId=" +
                              encodeURIComponent(accountingSelection.companyId ?? "")
                            : item.route

                    return (
                        <article className="card" key={item.title}>
                            <div className="lb">{stateLabels[item.state]}</div>
                            <h2>{item.title}</h2>
                            <p>{item.description}</p>
                            {item.route ? (
                                <button
                                    type="button"
                                    className="btn sec"
                                    disabled={!canOpen}
                                    onClick={() => route && navigate(route)}
                                >
                                    {!allowed
                                        ? "Sem permissão para esta empresa"
                                        : item.accountingArea && !accountingAllowed
                                            ? "Sem acesso contábil a esta empresa"
                                            : item.action ?? "Abrir"}
                                </button>
                            ) : null}
                        </article>
                    )
                })}
            </div>

            <Panel
                title="Por que não existe um botão “Importar Excel” único?"
                help="CPF/CNPJ, hierarquia de centros, saldo inicial, classificação contábil e fontes Questor têm regras diferentes."
            >
                <p>
                    O FINEMP prefere importações específicas com preview e validação a
                    tentar adivinhar a estrutura de qualquer planilha. Isso reduz
                    duplicidade e evita sobrescrever fatos financeiros por engano.
                </p>
            </Panel>
        </>
    )
}
