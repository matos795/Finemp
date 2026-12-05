import { useMutation, useQueryClient } from "@tanstack/react-query"
import { Modal } from "../../../components/finemp/modal"
import { QueryError } from "../../../components/finemp/query-error"
import { apiErrorStatus } from "../../../lib/api/api-errors"
import { FinancialEntryDialog } from "../../financial-entries/components/financial-entry-dialog"
import { useFinancialEntryCatalogs } from "../../financial-entries/hooks/use-financial-entry-catalogs"
import {
    amountInputFromDecimal,
    type FinancialEntryForm,
} from "../../financial-entries/lib/financial-entry-form"
import type { FinancialEntryCommandValues } from "../../financial-entries/types/financial-entry.types"
import { refreshCompanyFinancialData } from "../../financial-entries/lib/financial-entry-refresh"
import { createBillingOccurrenceFinancialEntry } from "../api/contracts-api"
import type { BillingOccurrenceLine } from "../types/contract.types"

export function BillingOccurrenceFinancialEntryDialog({
    companyId,
    competence,
    line,
    onClose,
}: {
    companyId: string
    competence: string
    line: BillingOccurrenceLine
    onClose: () => void
}) {
    const queryClient = useQueryClient()
    const { bankAccounts, categories, resultCenters } =
        useFinancialEntryCatalogs(companyId)

    const create = useMutation({
        mutationFn: (values: FinancialEntryCommandValues) =>
            createBillingOccurrenceFinancialEntry(
                companyId,
                line.occurrenceId!,
                {
                    documentDate: values.documentDate,
                    entryDate: values.entryDate,
                    bankAccountId: values.bankAccountId,
                    categoryId: values.categoryId,
                    resultCenterId: values.resultCenterId,
                    paymentMethod: values.paymentMethod,
                    documentNumber: values.documentNumber,
                    notes: values.notes,
                },
            ),
    })

    const loading =
        bankAccounts.isPending ||
        categories.isPending ||
        resultCenters.isPending

    if (loading) {
        return (
            <Modal
                labelledBy="billing-entry-loading-title"
                onClose={onClose}
            >
                <h2 id="billing-entry-loading-title">Criar lançamento da cobrança</h2>
                <div className="empty">Carregando contas e classificações…</div>
            </Modal>
        )
    }

    if (bankAccounts.isError || categories.isError) {
        return (
            <Modal
                labelledBy="billing-entry-error-title"
                onClose={onClose}
            >
                <h2 id="billing-entry-error-title">Criar lançamento da cobrança</h2>
                <QueryError
                    error={bankAccounts.error ?? categories.error}
                    messages={{
                        403: "Seu acesso financeiro não permite carregar contas ou categorias desta empresa.",
                    }}
                    fallback="Não foi possível carregar os dados necessários para o lançamento."
                />
                <div className="mact">
                    <button type="button" className="btn sec" onClick={onClose}>
                        Fechar
                    </button>
                </div>
            </Modal>
        )
    }

    const initialForm: FinancialEntryForm = {
        direction: line.direction,
        description: line.description,
        amount: amountInputFromDecimal(line.amount),
        documentDate: "",
        entryDate: "",
        competence,
        competenceEdited: true,
        dueDate: line.dueDate,
        bankAccountId: "",
        categoryId: "",
        partnerId: line.businessPartnerId,
        resultCenterId: "",
        costBehaviorOverride: "",
        paymentMethod: "",
        documentNumber: "",
        notes: "",
        paid: false,
        paymentDate: "",
    }

    return (
        <FinancialEntryDialog
            companyId={companyId}
            direction={line.direction}
            bankAccounts={bankAccounts.data ?? []}
            categories={categories.data ?? []}
            resultCenters={resultCenters.isError ? [] : resultCenters.data ?? []}
            initialForm={initialForm}
            lockedFields={[
                "direction",
                "partnerId",
                "description",
                "amount",
                "competence",
                "dueDate",
                "costBehaviorOverride",
                "paid",
                "paymentDate",
            ]}
            partnerLabelOverride={line.businessPartnerName}
            titleOverride={"Criar lançamento — " + line.businessPartnerName}
            createOverride={{
                submit: async (values) => {
                    await create.mutateAsync(values)
                    await Promise.all([
                        queryClient.invalidateQueries({
                            queryKey: ["billing-occurrences", companyId],
                        }),
                        refreshCompanyFinancialData(queryClient, companyId),
                    ])
                },
                pending: create.isPending,
                successMessage: "Lançamento financeiro criado a partir da cobrança.",
                describeError: (error) => {
                    const status = apiErrorStatus(error)
                    if (status === 403) {
                        return "Seu acesso não permite criar o lançamento financeiro."
                    }
                    if (status === 404) {
                        return "A cobrança gerada não está mais disponível."
                    }
                    if (status === 409) {
                        return "Os dados financeiros mudaram. Atualize a tela e tente novamente."
                    }
                    return "Não foi possível criar o lançamento da cobrança."
                },
            }}
            onClose={onClose}
        />
    )
}
