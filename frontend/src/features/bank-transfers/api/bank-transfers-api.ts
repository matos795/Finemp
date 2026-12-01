import { apiRequest } from "../../../lib/api/api-client.ts"
import type { PageResponse } from "../../../lib/api/pagination.types.ts"

/** `BankTransferResponse` (frontend-api-contract §16): nomes atuais e valor exato. */
export interface BankTransfer {
    id: string
    companyId: string
    originBankAccountId: string
    originBankAccountName: string
    destinationBankAccountId: string
    destinationBankAccountName: string
    transferDate: string
    amount: string
    description: string | null
    version: number
}

/** `values` do POST (§17): valor positivo em texto decimal exato. */
export interface BankTransferValues {
    originBankAccountId: string
    destinationBankAccountId: string
    transferDate: string
    amount: string
    description: string
}

export interface BankTransferCommandReceipt {
    companyId: string
    commandId: string
    transferId: string
    action: "CREATED" | "DELETED"
    version: number
}

export const BANK_TRANSFER_PAGE_SIZE = 50

function transfersPath(companyId: string) {
    return `/api/companies/${encodeURIComponent(companyId)}/bank-transfers`
}

/** `GET …/bank-transfers`: mais recente primeiro (transferDate desc). */
export function listBankTransfers(companyId: string, page: number): Promise<PageResponse<BankTransfer>> {
    const params = new URLSearchParams({ page: String(page), size: String(BANK_TRANSFER_PAGE_SIZE) })

    return apiRequest<PageResponse<BankTransfer>>(`${transfersPath(companyId)}?${params}`)
}

/** `POST …/bank-transfers` com Idempotency-Key (201 + recibo). */
export function createBankTransfer(
    companyId: string,
    values: BankTransferValues,
    idempotencyKey: string,
): Promise<BankTransferCommandReceipt> {
    return apiRequest<BankTransferCommandReceipt>(transfersPath(companyId), {
        method: "POST",
        headers: { "Idempotency-Key": idempotencyKey },
        body: JSON.stringify({ values }),
    })
}

/** `DELETE …/bank-transfers/{id}?expectedVersion=`: versão só na query, sem corpo. */
export function deleteBankTransfer(
    companyId: string,
    transfer: Pick<BankTransfer, "id" | "version">,
    idempotencyKey: string,
): Promise<BankTransferCommandReceipt> {
    const query = new URLSearchParams({ expectedVersion: String(transfer.version) })

    return apiRequest<BankTransferCommandReceipt>(
        `${transfersPath(companyId)}/${encodeURIComponent(transfer.id)}?${query}`,
        { method: "DELETE", headers: { "Idempotency-Key": idempotencyKey } },
    )
}
