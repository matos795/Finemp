/** RECEIVED: forma efetiva da baixa; OPEN: forma planejada do lançamento (#717). */
export type ReceivedPaymentsBasis = "RECEIVED" | "OPEN"

export interface ReceivedPaymentMethodTotal {
    /** null = forma não informada/desconhecida. */
    paymentMethod: string | null
    paymentCount: number
    totalAmount: string
}

export interface ReceivedPaymentsByMethodReport {
    basis: ReceivedPaymentsBasis
    from: string
    to: string
    totalCount: number
    totalAmount: string
    methods: ReceivedPaymentMethodTotal[]
}
