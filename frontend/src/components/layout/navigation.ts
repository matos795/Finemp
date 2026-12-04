import type {
    CompanyPermission,
    PlatformPermission,
} from "../../features/auth/types/auth.types"
import type { MenuIconName } from "./menu-icons"

export interface NavigationItem {
    id: string
    label: string
    /**
     * Rota React publicada. Sem rota = tela do roadmap ainda não ligada à
     * API: continua declarada aqui, mas não aparece no menu.
     */
    path?: string
    /** Qualquer uma das permissões libera o item (só UX; o backend autoriza). */
    permissions?: CompanyPermission[]
    /** Cada grupo exige ao menos uma permissão; todos os grupos devem passar. */
    permissionGroups?: CompanyPermission[][]
    /** Permissões do plano SaaS, separadas das permissões de Company. */
    platformPermissions?: PlatformPermission[]
}

/** Item publicado: existe rota real e ele pode ser navegado. */
export type AvailableNavigationItem = NavigationItem & {
    path: string
    available: true
}

/** Item homologado ainda sem rota publicada. Nunca recebe destino de navegação. */
export type RoadmapNavigationItem = NavigationItem & {
    path?: undefined
    available: false
}

export type VisibleNavigationItem =
    | AvailableNavigationItem
    | RoadmapNavigationItem

export interface NavigationModule {
    id: string
    label: string
    icon: MenuIconName
    items: NavigationItem[]
}

export interface VisibleNavigationModule extends Omit<NavigationModule, "items"> {
    items: VisibleNavigationItem[]
    /**
     * Módulo de uma única tela no protótipo ("unico"): vira link direto com
     * o nome do módulo. Módulos com várias telas continuam em acordeão
     * mesmo quando só uma está disponível, para o nome da tela aparecer.
     */
    standalone: boolean
}

/**
 * Menu do protótipo homologado (MENU), na mesma ordem e com os mesmos nomes.
 * Telas ainda não ligadas à API não têm rota: ficam declaradas como roadmap,
 * mas `visibleNavigation` não as mostra.
 */
export const navigationModules: NavigationModule[] = [
    {
        id: "admin",
        label: "Administração",
        icon: "cad",
        items: [
            {
                id: "adminOnboarding",
                label: "Onboarding SaaS",
                path: "/admin",
                platformPermissions: [
                    "ACCOUNTING_FIRM_VIEW",
                    "ACCOUNTING_FIRM_CREATE",
                    "PLATFORM_USER_MANAGE",
                ],
            },
            {
                id: "admUsers",
                label: "Usuários e acessos",
                path: "/admin/users",
                platformPermissions: ["PLATFORM_USER_MANAGE"],
            },
            {
                id: "admLog",
                label: "Registro de atividades",
                path: "/admin/activity-log",
                platformPermissions: ["SYSTEM_ADMIN"],
            },
            {
                id: "admClientes",
                label: "Clientes FINEMP",
                path: "/admin/clients",
                platformPermissions: ["ACCOUNTING_FIRM_VIEW"],
            },
        ],
    },
    {
        id: "fluxo",
        label: "Fluxo de caixa",
        icon: "fluxo",
        items: [
            {
                id: "painel",
                label: "Painel",
                path: "/dashboard",
                permissions: ["DASHBOARD_VIEW"],
            },
            {
                id: "lanc",
                label: "Lançamentos",
                path: "/financial-entries",
                permissions: ["FINANCIAL_ENTRY_VIEW", "FINANCIAL_ENTRY_MANAGE"],
            },
            {
                id: "agenda",
                label: "Pagar e receber",
                path: "/cash-flow/schedule",
                permissions: ["FINANCIAL_ENTRY_VIEW", "FINANCIAL_ENTRY_MANAGE"],
            },
            {
                id: "ext",
                label: "Extratos e conciliação",
                path: "/statements",
                permissions: ["FINANCIAL_ENTRY_VIEW", "FINANCIAL_ENTRY_MANAGE"],
            },
            {
                id: "mensal",
                label: "Fluxo mensal",
                path: "/cash-flow/monthly",
                permissions: ["FINANCIAL_ENTRY_VIEW", "FINANCIAL_ENTRY_MANAGE"],
            },
            {
                id: "diario",
                label: "Fluxo diário",
                path: "/cash-flow/daily",
                permissions: ["FINANCIAL_ENTRY_VIEW", "FINANCIAL_ENTRY_MANAGE"],
            },
            {
                id: "bancos",
                label: "Contas e saldos",
                path: "/cash-flow/accounts",
                permissionGroups: [
                    ["BANK_ACCOUNT_VIEW", "BANK_ACCOUNT_MANAGE"],
                    ["FINANCIAL_ENTRY_VIEW", "FINANCIAL_ENTRY_MANAGE"],
                ],
            },
            {
                // Transferências entre contas da empresa (#595).
                id: "transf",
                label: "Transferências",
                path: "/cash-flow/transfers",
                permissions: ["BANK_ACCOUNT_VIEW", "BANK_ACCOUNT_MANAGE"],
            },
        ],
    },
    {
        id: "rel",
        label: "Relatórios",
        icon: "rel",
        items: [
            {
                id: "relRec",
                label: "Contas a receber em aberto",
                path: "/reports/receivables",
                permissions: ["FINANCIAL_ENTRY_VIEW", "FINANCIAL_ENTRY_MANAGE"],
            },
            {
                id: "relPag",
                label: "Contas a pagar em aberto",
                path: "/reports/payables",
                permissions: ["FINANCIAL_ENTRY_VIEW", "FINANCIAL_ENTRY_MANAGE"],
            },
            {
                // DRE operacional (#41), parcial: só lançamentos financeiros.
                // A DRE contábil (Questor) segue separada em "Demais" (PA7).
                id: "dre",
                label: "DRE (competência)",
                path: "/reports/dre",
                permissions: ["FINANCIAL_ENTRY_VIEW", "FINANCIAL_ENTRY_MANAGE"],
            },
            {
                id: "conc",
                label: "Conciliação caixa × DRE",
                path: "/reports/cash-vs-dre",
                permissions: ["FINANCIAL_ENTRY_VIEW", "FINANCIAL_ENTRY_MANAGE"],
            },
            {
                id: "ciclo",
                label: "Ciclo financeiro e prazos",
                path: "/reports/working-capital-cycle",
                permissions: ["FINANCIAL_ENTRY_VIEW", "FINANCIAL_ENTRY_MANAGE"],
            },
            {
                id: "ncg",
                label: "Capital de giro (NCG)",
                path: "/reports/working-capital",
                permissionGroups: [
                    ["FINANCIAL_ENTRY_VIEW", "FINANCIAL_ENTRY_MANAGE"],
                    ["BANK_ACCOUNT_VIEW", "BANK_ACCOUNT_MANAGE"],
                ],
            },
            {
                id: "bal",
                label: "Balanço patrimonial",
                path: "/reports/balance",
                permissions: ["BALANCE_SHEET_VIEW"],
            },
            {
                id: "indFin",
                label: "Indicadores financeiros",
                path: "/reports/financial-indicators",
                permissionGroups: [
                    ["BALANCE_SHEET_VIEW"],
                    ["FINANCIAL_ENTRY_VIEW", "FINANCIAL_ENTRY_MANAGE"],
                ],
            },
            {
                id: "balCompl",
                label: "Complementos patrimoniais",
                path: "/reports/balance/adjustments",
                permissions: ["BALANCE_SHEET_VIEW", "FINANCIAL_ENTRY_MANAGE"],
            },
            { id: "indServ", label: "Indicadores de serviços" },
            {
                id: "consist",
                label: "Verificação de consistência",
                path: "/reports/consistency",
                permissions: [
                    "CONTRACT_VIEW",
                    "CONTRACT_MANAGE",
                    "BILLING_VIEW",
                    "BILLING_MANAGE",
                    "DEBT_VIEW",
                    "DEBT_MANAGE",
                    "INVENTORY_VIEW",
                    "INVENTORY_MANAGE",
                ],
            },
            {
                id: "relApres",
                label: "Apresentação de resultados",
                path: "/reports/presentation",
                permissions: ["FINANCIAL_ENTRY_VIEW", "FINANCIAL_ENTRY_MANAGE"],
            },
        ],
    },
    {
        id: "grp",
        label: "Grupo de empresas",
        icon: "grp",
        items: [
            { id: "grpCons", label: "Consolidado (fluxo e DRE)" },
            { id: "grpSoc", label: "Estrutura societária" },
        ],
    },
    {
        id: "div",
        label: "Endividamento",
        icon: "div",
        items: [
            {
                id: "divPainel",
                label: "Visão geral",
                path: "/debts/overview",
                permissions: ["DEBT_VIEW", "DEBT_MANAGE"],
            },
            {
                id: "divBanco",
                label: "Bancos",
                path: "/debts/banks",
                permissions: ["DEBT_VIEW", "DEBT_MANAGE"],
            },
            {
                id: "divForn",
                label: "Fornecedores",
                path: "/debts/suppliers",
                permissions: ["DEBT_VIEW", "DEBT_MANAGE"],
            },
            {
                id: "divImp",
                label: "Impostos",
                path: "/debts/taxes",
                permissions: ["DEBT_VIEW", "DEBT_MANAGE"],
            },
            {
                id: "divTerc",
                label: "Terceiros",
                path: "/debts/third-parties",
                permissions: ["DEBT_VIEW", "DEBT_MANAGE"],
            },
            {
                id: "divCron",
                label: "Cronograma de pagamentos",
                path: "/debts/schedule",
                permissions: ["DEBT_VIEW", "DEBT_MANAGE"],
            },
        ],
    },
    {
        id: "crm",
        label: "Comercial",
        icon: "crm",
        items: [
            {
                id: "crmFunil",
                label: "Funil de vendas",
                path: "/sales/pipeline",
                permissions: ["CRM_VIEW", "CRM_MANAGE"],
            },
            {
                id: "crmAtiv",
                label: "Agenda de follow-ups",
                path: "/sales/activities",
                permissions: ["CRM_VIEW", "CRM_MANAGE"],
            },
            {
                id: "crmCli",
                label: "Carteira e ficha do cliente",
                path: "/sales/portfolio",
                permissions: ["CRM_VIEW", "CRM_MANAGE"],
            },
            {
                id: "crmInd",
                label: "Indicadores comerciais",
                path: "/sales/indicators",
                permissions: ["CRM_VIEW", "CRM_MANAGE"],
            },
        ],
    },
    {
        id: "pes",
        label: "Gestão de pessoas",
        icon: "pes",
        items: [
            {
                // #462: cadastro operacional mínimo (sem salário, documentos
                // ou regra trabalhista). Custo por funcionário segue roadmap (#45).
                id: "func",
                label: "Funcionários",
                path: "/people/employees",
                permissions: ["EMPLOYEE_VIEW", "EMPLOYEE_MANAGE"],
            },
            { id: "pesCusto", label: "Custo por funcionário" },
            {
                id: "pesCargo",
                label: "Cargos e descrições (DRC)",
                path: "/people/job-positions",
                permissions: ["EMPLOYEE_VIEW", "EMPLOYEE_MANAGE"],
            },
            { id: "pesAval", label: "Avaliação de desempenho" },
            { id: "pesPdi", label: "PDI e feedbacks" },
            { id: "pes9box", label: "Matriz 9-box e sucessão" },
        ],
    },
    {
        id: "ctr",
        label: "Clientes",
        icon: "ctr",
        items: [
            {
                id: "ctr",
                label: "Contratos e reajustes",
                path: "/contracts",
                permissions: ["CONTRACT_VIEW", "CONTRACT_MANAGE"],
            },
            {
                id: "ctrInad",
                label: "Inadimplência e cobrança",
                path: "/clients/delinquency",
                permissions: ["FINANCIAL_ENTRY_VIEW", "FINANCIAL_ENTRY_MANAGE"],
            },
            {
                id: "ctrFormas",
                label: "Recebimentos por forma",
                path: "/clients/receipts-by-method",
                permissions: ["FINANCIAL_ENTRY_VIEW", "FINANCIAL_ENTRY_MANAGE"],
            },
            {
                id: "fatMes",
                label: "Faturamento do mês",
                path: "/clients/monthly-billing",
                permissions: ["CONTRACT_VIEW", "CONTRACT_MANAGE"],
            },
            {
                id: "nf",
                label: "Notas fiscais",
                path: "/clients/service-invoices",
                permissions: ["BILLING_VIEW", "BILLING_MANAGE"],
            },
        ],
    },
    {
        id: "est",
        label: "Estoque",
        icon: "est",
        items: [
            {
                id: "estProd",
                label: "Produtos e saldos",
                path: "/inventory/products",
                permissions: ["INVENTORY_VIEW", "INVENTORY_MANAGE"],
            },
            {
                id: "estMov",
                label: "Movimentações (kardex)",
                path: "/inventory/movements",
                permissions: ["INVENTORY_VIEW", "INVENTORY_MANAGE"],
            },
            { id: "estNfe", label: "Notas fiscais (XML)" },
            { id: "estPreco", label: "Formação de preço" },
        ],
    },
    {
        id: "pat",
        label: "Bens",
        icon: "pat",
        items: [
            {
                id: "bens",
                label: "Controle de bens",
                path: "/assets",
                permissions: ["ASSET_VIEW", "ASSET_MANAGE"],
            },
        ],
    },
    {
        id: "pln",
        label: "Planejamento",
        icon: "pln",
        items: [
            {
                id: "plnCron",
                label: "Cronograma de encontros",
                path: "/planning/meetings",
                permissions: ["PLANNING_VIEW", "PLANNING_MANAGE"],
            },
            {
                id: "plnMetas",
                label: "Metas e indicadores",
                path: "/planning/goals",
                permissions: ["PLANNING_VIEW", "PLANNING_MANAGE"],
            },
            {
                id: "plnAcoes",
                label: "Plano de ação",
                path: "/planning/actions",
                permissions: ["PLANNING_VIEW", "PLANNING_MANAGE"],
            },
        ],
    },
    {
        id: "orc",
        label: "Orçamentos",
        icon: "orc",
        items: [
            { id: "orc", label: "Painel do orçamento" },
            { id: "orcRxP", label: "Real × previsto e versões" },
            { id: "orcPlano", label: "Plano orçamentário" },
            { id: "orcPes", label: "Planejamento de pessoal" },
            { id: "orcFix", label: "Gastos fixos" },
            { id: "orcVar", label: "Gastos variáveis" },
            { id: "orcDre", label: "DRE orçada × realizada" },
            { id: "orcFat", label: "Faturamento" },
            { id: "orcRank", label: "Ranking de gastos" },
            { id: "orcPe", label: "Ponto de equilíbrio" },
            { id: "orcCen", label: "Cenários" },
        ],
    },
    {
        id: "cad",
        label: "Cadastros",
        icon: "cad",
        items: [
            { id: "empresas", label: "Empresas", path: "/companies" },
            {
                id: "cadEmp",
                label: "Dados da empresa",
                path: "/company-details",
            },
            {
                id: "parc",
                label: "Clientes e fornecedores",
                path: "/business-partners",
                permissions: ["BUSINESS_PARTNER_VIEW", "BUSINESS_PARTNER_MANAGE"],
            },
            {
                id: "cadContas",
                label: "Contas bancárias",
                path: "/bank-accounts",
                permissions: ["BANK_ACCOUNT_VIEW", "BANK_ACCOUNT_MANAGE"],
            },
            {
                id: "cadPlano",
                label: "Plano de contas",
                path: "/financial-categories",
                permissions: [
                    "FINANCIAL_CATEGORY_VIEW",
                    "FINANCIAL_CATEGORY_STRUCTURE_MANAGE",
                    "FINANCIAL_CATEGORY_MANAGE",
                ],
            },
            {
                id: "cr",
                label: "Centros de resultado",
                path: "/result-centers",
                permissions: ["RESULT_CENTER_VIEW", "RESULT_CENTER_MANAGE"],
            },
        ],
    },
    {
        id: "ajuda",
        label: "Ajuda",
        icon: "ajuda",
        items: [
            { id: "faq", label: "Perguntas frequentes", path: "/help/faq" },
            { id: "tutor", label: "Tutoriais guiados", path: "/help/tutorials" },
        ],
    },
    {
        id: "dem",
        label: "Demais",
        icon: "dem",
        items: [
            {
                id: "ctb",
                label: "Contabilidade",
                path: "/accounting-movements",
                permissions: ["ACCOUNTING_MOVEMENT_VIEW"],
            },
            {
                id: "perFech",
                label: "Fechamento de períodos",
                path: "/financial-periods",
                permissions: [
                    "FINANCIAL_PERIOD_VIEW",
                    "FINANCIAL_PERIOD_CLOSE",
                    "FINANCIAL_PERIOD_REOPEN",
                ],
            },
            {
                id: "audit",
                label: "Trilha de auditoria",
                path: "/audit",
                platformPermissions: ["SYSTEM_ADMIN"],
            },
            {
                id: "impexp",
                label: "Importação e exportação",
                path: "/imports",
                permissions: [
                    "BUSINESS_PARTNER_VIEW",
                    "BUSINESS_PARTNER_MANAGE",
                    "RESULT_CENTER_VIEW",
                    "RESULT_CENTER_MANAGE",
                    "ACCOUNT_CLASSIFICATION_VIEW",
                    "ACCOUNT_CLASSIFICATION_MANAGE",
                    "ACCOUNTING_IMPORT_MANAGE",
                    "QUESTOR_SYNC",
                    "BANK_ACCOUNT_VIEW",
                    "BANK_ACCOUNT_MANAGE",
                    "FINANCIAL_CATEGORY_VIEW",
                    "FINANCIAL_CATEGORY_STRUCTURE_MANAGE",
                    "FINANCIAL_CATEGORY_MANAGE",
                    "INVENTORY_VIEW",
                    "INVENTORY_MANAGE",
                ],
            },
            { id: "backup", label: "Backup" },
            {
                // PA7: a DRE contábil (Questor) já existente não tem lugar no
                // menu homologado; fica em "Demais" até decisão de produto.
                id: "dreContabil",
                label: "DRE contábil",
                path: "/dre",
                permissions: ["DRE_VIEW"],
            },
        ],
    },
]

/** Item visível: sem permissão exigida ou com qualquer uma delas. */
export function isItemVisible(
    item: NavigationItem,
    hasPermission: (permission: CompanyPermission) => boolean,
    hasPlatformPermission: (permission: PlatformPermission) => boolean,
) {
    const companyVisible =
        !item.permissions ||
        item.permissions.some(hasPermission)

    const groupedCompanyVisible =
        !item.permissionGroups ||
        item.permissionGroups.every((group) => group.some(hasPermission))

    const platformVisible =
        !item.platformPermissions ||
        item.platformPermissions.some(hasPlatformPermission)

    return companyVisible && groupedCompanyVisible && platformVisible
}

/**
 * Menu exibido.
 *
 * Usuários comuns recebem apenas itens publicados e autorizados.
 * SYSTEM_ADMIN pode incluir também o roadmap homologado: item sem rota
 * continua explicitamente indisponível e nunca ganha um destino sintético.
 */
export function visibleNavigation(
    modules: NavigationModule[],
    hasPermission: (permission: CompanyPermission) => boolean,
    hasPlatformPermission: (permission: PlatformPermission) => boolean,
    includeRoadmap = false,
): VisibleNavigationModule[] {
    return modules
        .map((module) => ({
            ...module,
            standalone: module.items.length === 1,
            items: module.items.flatMap((item): VisibleNavigationItem[] => {
                if (
                    item.path !== undefined &&
                    isItemVisible(item, hasPermission, hasPlatformPermission)
                ) {
                    return [{ ...item, path: item.path, available: true }]
                }

                if (includeRoadmap && item.path === undefined) {
                    return [{
                        id: item.id,
                        label: item.label,
                        permissions: item.permissions,
                        permissionGroups: item.permissionGroups,
                        platformPermissions: item.platformPermissions,
                        available: false,
                    }]
                }

                return []
            }),
        }))
        .filter((module) => module.items.length > 0)
}

export function findNavigationByPath(
    modules: NavigationModule[],
    pathname: string,
) {
    let bestMatch: { module: NavigationModule; item: NavigationItem } | null = null

    for (const module of modules) {
        for (const item of module.items) {
            if (
                item.path === undefined ||
                (pathname !== item.path &&
                    !pathname.startsWith(`${item.path}/`))
            ) {
                continue
            }

            if (
                bestMatch === null ||
                item.path.length > (bestMatch.item.path?.length ?? 0)
            ) {
                bestMatch = { module, item }
            }
        }
    }

    return bestMatch
}
