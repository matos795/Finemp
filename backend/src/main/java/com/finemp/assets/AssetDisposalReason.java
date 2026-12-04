package com.finemp.assets;

/**
 * Motivos de baixa homologados na referência: Venda, Troca na compra de outro bem,
 * Sucata/descarte, Perda/furto/roubo e Doação. Só venda e troca têm valor recebido.
 */
public enum AssetDisposalReason {
    SALE(true),
    TRADE_IN(true),
    SCRAP(false),
    LOSS(false),
    DONATION(false);

    private final boolean hasConsideration;

    AssetDisposalReason(boolean hasConsideration) {
        this.hasConsideration = hasConsideration;
    }

    /** Venda/troca: exige valor positivo e admite comprador. */
    public boolean hasConsideration() {
        return hasConsideration;
    }
}
