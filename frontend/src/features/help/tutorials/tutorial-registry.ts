import type { CompanyPermission } from "../../auth/types/auth.types.ts"

/**
 * Tutoriais guiados por tela (#701).
 *
 * Cada passo só explica e destaca um elemento marcado com `data-tutorial-id`.
 * Passos são dados puros (sem funções): o tutorial nunca clica, abre formulário,
 * grava, baixa, estorna, exclui nem gera nada.
 */
export interface TutorialStep {
    /** Valor de `data-tutorial-id` do alvo. Sem alvo, o passo aparece centralizado. */
    target?: string
    title: string
    body: string
}

export interface GuidedTutorial {
    id: string
    title: string
    /** Rota da tela onde o tutorial roda. */
    route: string
    /** Basta uma destas permissões para a tela abrir. */
    permissions: CompanyPermission[]
    steps: TutorialStep[]
}

export const guidedTutorials: GuidedTutorial[] = [
    {
        id: "bank-accounts",
        title: "Contas bancárias e caixa",
        route: "/bank-accounts",
        permissions: ["BANK_ACCOUNT_VIEW", "BANK_ACCOUNT_MANAGE"],
        steps: [
            {
                title: "Contas bancárias e caixa",
                body: "Aqui ficam as contas de onde o dinheiro entra e sai. Toda empresa precisa de pelo menos uma conta antes do primeiro lançamento.",
            },
            {
                target: "bank-accounts-filters",
                title: "Buscar",
                body: "Filtre as contas pelo nome ou pela situação.",
            },
            {
                target: "bank-accounts-table",
                title: "Suas contas",
                body: "Cada linha é uma conta, com o saldo inicial e a data em que o controle começa. Lance só os movimentos a partir dessa data.",
            },
            {
                target: "bank-accounts-new",
                title: "Nova conta",
                body: "Use + Conta para cadastrar outra conta ou o caixa da empresa. O tutorial não cria nada: o botão só funciona quando você clicar.",
            },
        ],
    },
    {
        id: "financial-categories",
        title: "Plano de contas",
        route: "/financial-categories",
        permissions: [
            "FINANCIAL_CATEGORY_VIEW",
            "FINANCIAL_CATEGORY_STRUCTURE_MANAGE",
            "FINANCIAL_CATEGORY_MANAGE",
        ],
        steps: [
            {
                title: "Plano de contas",
                body: "As categorias dizem o que é cada entrada e saída e alimentam o fluxo de caixa e a DRE. Os lançamentos usam sempre uma subcategoria.",
            },
            {
                target: "financial-categories-standard-plan",
                title: "Plano padrão",
                body: "Se a empresa ainda não tem categorias, aplique o plano padrão FINEMP para começar com grupos e subcategorias prontos.",
            },
            {
                target: "financial-categories-filters",
                title: "Filtros",
                body: "Busque por nome e separe receitas de despesas.",
            },
            {
                target: "financial-categories-new-group",
                title: "Novo grupo",
                body: "Crie um grupo próprio quando o plano padrão não tiver o que a empresa precisa. Dentro dele você cadastra as subcategorias.",
            },
            {
                target: "financial-categories-table",
                title: "Grupos e subcategorias",
                body: "Cada grupo mostra suas subcategorias e em que linha da DRE elas entram.",
            },
        ],
    },
    {
        id: "financial-entries",
        title: "Lançamentos",
        route: "/financial-entries",
        permissions: ["FINANCIAL_ENTRY_VIEW", "FINANCIAL_ENTRY_MANAGE"],
        steps: [
            {
                title: "Lançamentos",
                body: "Aqui ficam todas as receitas e despesas da empresa, em aberto ou já pagas.",
            },
            {
                target: "financial-entries-onboarding",
                title: "Antes do primeiro lançamento",
                body: "Se faltar conta bancária ou categoria, este aviso mostra o que fazer antes de lançar.",
            },
            {
                target: "financial-entries-new-income",
                title: "+ Entrada",
                body: "Registra uma receita: descrição, valor, competência, vencimento, conta e categoria.",
            },
            {
                target: "financial-entries-new-expense",
                title: "+ Saída",
                body: "Registra uma despesa com os mesmos dados. Você pode repetir ou parcelar.",
            },
            {
                target: "financial-entries-filters",
                title: "Filtros",
                body: "Filtre por período, tipo, situação, conta, categoria e centro de resultado. Para ver o que já foi pago, use a situação Pago.",
            },
            {
                target: "financial-entries-export",
                title: "Exportar",
                body: "Baixa um arquivo .csv com todos os lançamentos do filtro atual, para abrir no Excel.",
            },
            {
                target: "financial-entries-table",
                title: "A lista",
                body: "Cada linha mostra vencimento, valor e situação. As ações ficam na última coluna.",
            },
            {
                target: "financial-entry-settle",
                title: "Pagar ou receber",
                body: "Em um lançamento em aberto, este botão abre o formulário da baixa. Nada muda até você conferir os dados e confirmar.",
            },
            {
                target: "financial-entry-reverse",
                title: "Desfazer baixa",
                body: "Em um lançamento já pago, este botão desfaz a baixa (estorno) e devolve o título para em aberto, sempre com confirmação.",
            },
        ],
    },
    {
        id: "cash-flow-schedule",
        title: "Pagar e receber",
        route: "/cash-flow/schedule",
        permissions: ["FINANCIAL_ENTRY_VIEW", "FINANCIAL_ENTRY_MANAGE"],
        steps: [
            {
                title: "Pagar e receber",
                body: "A agenda dos títulos em aberto, por vencimento, para dar baixa sem sair da tela.",
            },
            {
                target: "schedule-direction",
                title: "A pagar ou a receber",
                body: "Escolha se quer ver as contas a pagar ou as contas a receber.",
            },
            {
                target: "schedule-as-of",
                title: "Posição em",
                body: "A data de referência para calcular os dias de atraso.",
            },
            {
                target: "schedule-table",
                title: "Títulos em aberto",
                body: "Cada linha é um título, com vencimento, dias de atraso e valor.",
            },
            {
                target: "schedule-settle",
                title: "Pagar ou Receber",
                body: "Abre o formulário da baixa. Confira data, valor e conta e confirme. Depois, os saldos e relatórios já mostram o pagamento.",
            },
        ],
    },
    {
        id: "statements",
        title: "Extratos e conciliação",
        route: "/statements",
        permissions: ["FINANCIAL_ENTRY_VIEW", "FINANCIAL_ENTRY_MANAGE"],
        steps: [
            {
                title: "Extratos e conciliação",
                body: "Aqui você confere o extrato do banco com os lançamentos, para o saldo do sistema bater com o banco.",
            },
            {
                target: "statement-import",
                title: "Importar extrato",
                body: "Escolha a conta e o arquivo do extrato. Você vê uma prévia antes de importar.",
            },
            {
                target: "statement-status",
                title: "Situação dos movimentos",
                body: "Separe os movimentos pendentes, conciliados e ignorados.",
            },
            {
                target: "statement-items",
                title: "Movimentos",
                body: "Cada linha é um movimento do banco. Os pendentes trazem sugestões de lançamento correspondente.",
            },
            {
                target: "statement-reconcile",
                title: "Conciliar",
                body: "Quando já existe o lançamento, Conciliar liga o movimento a ele.",
            },
            {
                target: "statement-create-entry",
                title: "Criar lançamento",
                body: "Quando o fato ainda não foi lançado, cria o lançamento a partir do movimento.",
            },
            {
                target: "statement-ignore",
                title: "Ignorar",
                body: "Para o movimento que não deve virar financeiro. Ele pode voltar para pendente depois.",
            },
            {
                target: "statement-unreconcile",
                title: "Desconciliar",
                body: "Em um movimento conciliado, desfaz só o vínculo e o devolve para pendente. O lançamento e a baixa continuam como estão; para desfazer a baixa, use Lançamentos.",
            },
        ],
    },
    {
        id: "managerial-balance-sheet",
        title: "Balanço patrimonial",
        route: "/reports/balance",
        permissions: ["BALANCE_SHEET_VIEW"],
        steps: [
            {
                title: "Balanço patrimonial",
                body: "Esta tela mostra a posição gerencial da empresa em uma data. Ela reúne somente fontes que o FINEMP consegue reconstruir com segurança.",
            },
            {
                target: "balance-date-base",
                title: "Escolha a data-base",
                body: "A data-base responde: como estava a empresa neste dia? Ao trocar a data, o FINEMP refaz a posição histórica.",
            },
            {
                target: "balance-totals",
                title: "Ativo, Passivo e Patrimônio líquido",
                body: "Ativo mostra os recursos e direitos; Passivo mostra as obrigações; Patrimônio líquido é a diferença entre os dois. Os valores já vêm calculados pelo sistema.",
            },
            {
                target: "balance-coverage",
                title: "Confira a cobertura",
                body: "Se o Balanço estiver parcial, esta área informa exatamente quais fontes já estão incluídas e quais ainda não estão. Uma fonte indisponível não significa valor zero.",
            },
            {
                target: "balance-sections",
                title: "Veja a composição",
                body: "Aqui o total é separado entre curto e longo prazo. Use esta composição para entender de onde vêm os valores apresentados no topo.",
            },
            {
                title: "Complementos patrimoniais",
                body: "Quando a empresa tiver um valor patrimonial que o FINEMP ainda não obtém de outra fonte, um usuário com permissão de gestão pode cadastrá-lo em Complementos patrimoniais.",
            },
        ],
    },
    {
        id: "managerial-balance-adjustments",
        title: "Complementos patrimoniais",
        route: "/reports/balance/adjustments",
        permissions: ["FINANCIAL_ENTRY_MANAGE"],
        steps: [
            {
                title: "Complementos patrimoniais",
                body: "Use esta tela para informar valores gerenciais que precisam participar do Balanço e ainda não vêm de outra fonte do FINEMP.",
            },
            {
                target: "balance-adjustments-filters",
                title: "Grupo e situação",
                body: "O grupo define onde o valor aparece no Balanço. Filtre também entre itens ativos e inativos para consultar o histórico.",
            },
            {
                target: "balance-adjustments-new",
                title: "Novo complemento",
                body: "Cadastre descrição, grupo, valor e vigência. O valor é sempre positivo; o grupo define se ele pertence ao Ativo ou ao Passivo.",
            },
            {
                target: "balance-adjustments-table",
                title: "Vigência e histórico",
                body: "A lista mostra desde quando cada item vale e, quando houver, até quando. Desativar preserva o histórico em vez de apagar o cadastro.",
            },
        ],
    },
]

export interface CatalogGuide {
    tutorialId: string
    label: string
}

export interface CatalogTutorial {
    title: string
    steps: string[]
    /** Tutoriais guiados das telas usadas neste fluxo, na ordem. */
    guides: CatalogGuide[]
}

/** Catálogo em texto de /help/tutorials. */
export const tutorialCatalog: CatalogTutorial[] = [
    {
        title: "Migrar cadastros iniciais",
        steps: [
            "Abra Cadastros › Clientes e fornecedores, baixe o template FINEMP e preencha os dados que deseja criar.",
            "Importe o CSV, confira o preview e corrija qualquer linha inválida antes de aplicar. Documentos já cadastrados são preservados.",
            "Abra Cadastros › Centros de resultado, baixe o template e coloque cada centro pai antes de seus subcentros.",
            "Confira o preview dos centros e corrija códigos duplicados, linhas inválidas ou filhos cujo pai ainda não esteja disponível.",
            "Abra Estoque › Produtos e saldos, baixe o template FINEMP e importe os produtos por SKU. SKU já cadastrado é preservado; saldo inicial pode ser informado no mesmo arquivo.",
            "Cadastre Contas bancárias e caixa manualmente: saldo inicial e data de abertura são fatos financeiros e não são importados por um arquivo genérico.",
            "Em Plano de contas, aplique o plano padrão FINEMP ou mantenha as categorias necessárias antes do primeiro lançamento.",
        ],
        guides: [],
    },
    {
        title: "Preparar uma empresa para o primeiro lançamento",
        steps: [
            "Confirme que existe pelo menos uma conta bancária.",
            "Abra Plano de contas e aplique/crie as categorias necessárias.",
            "Abra Lançamentos e registre a receita ou despesa com competência e vencimento.",
        ],
        guides: [
            { tutorialId: "bank-accounts", label: "Contas bancárias" },
            { tutorialId: "financial-categories", label: "Plano de contas" },
            { tutorialId: "financial-entries", label: "Lançamentos" },
        ],
    },
    {
        title: "Registrar pagamento ou recebimento",
        steps: [
            "Abra Pagar e receber ou o lançamento desejado.",
            "Escolha a ação de baixa.",
            "Informe os dados solicitados e confirme.",
            "Confira Painel, Contas e saldos e os relatórios após a operação.",
        ],
        guides: [
            { tutorialId: "cash-flow-schedule", label: "Pagar e receber" },
            { tutorialId: "financial-entries", label: "Lançamentos" },
        ],
    },
    {
        title: "Estornar uma baixa",
        steps: [
            "Abra o lançamento já realizado (filtre a situação Pago em Lançamentos).",
            "Use a ação Desfazer baixa.",
            "Confirme que o período está aberto e finalize o comando.",
            "Confira se o título voltou ao estado anterior e se os saldos foram revertidos.",
        ],
        guides: [{ tutorialId: "financial-entries", label: "Lançamentos" }],
    },
    {
        title: "Conciliar um extrato",
        steps: [
            "Importe ou abra os movimentos em Extratos e conciliação.",
            "Para um movimento com título existente, escolha Conciliar.",
            "Para um fato ainda não registrado, escolha Criar lançamento.",
            "Para um movimento que não deve virar financeiro, use Ignorar.",
        ],
        guides: [{ tutorialId: "statements", label: "Extratos e conciliação" }],
    },
    {
        title: "Conferir o Balanço patrimonial",
        steps: [
            "Abra Relatórios › Balanço patrimonial e escolha a data-base.",
            "Confira Ativo, Passivo e Patrimônio líquido.",
            "Leia a cobertura antes de considerar o Balanço completo.",
            "Quando necessário e permitido, mantenha os Complementos patrimoniais com sua vigência.",
        ],
        guides: [
            { tutorialId: "managerial-balance-sheet", label: "Balanço patrimonial" },
            { tutorialId: "managerial-balance-adjustments", label: "Complementos patrimoniais" },
        ],
    },
]

function normalizePath(pathname: string) {
    const trimmed = pathname.replace(/\/+$/, "")
    return trimmed === "" ? "/" : trimmed
}

export function findGuidedTutorial(id: string): GuidedTutorial | null {
    return guidedTutorials.find((tutorial) => tutorial.id === id) ?? null
}

/** Tutorial da tela atual, ou null quando a rota ainda não tem tutorial guiado. */
export function tutorialForPath(pathname: string): GuidedTutorial | null {
    const path = normalizePath(pathname)
    return guidedTutorials.find((tutorial) => tutorial.route === path) ?? null
}

export function canOpenTutorial(
    tutorial: GuidedTutorial,
    hasPermission: (permission: CompanyPermission) => boolean,
) {
    return tutorial.permissions.some((permission) => hasPermission(permission))
}
