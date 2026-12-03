/** Forma ausente (baixa sem forma efetiva, ou lançamento sem forma) é apresentação, não uma forma. */
export function paymentMethodLabel(paymentMethod: string | null) {
    return paymentMethod ?? "Não informado"
}
