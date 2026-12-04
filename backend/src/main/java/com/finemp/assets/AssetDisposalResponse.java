package com.finemp.assets;

import java.time.LocalDate;
import java.util.UUID;

/** Baixa vigente; valor contábil e ganho/perda são derivados, não gravados. */
public record AssetDisposalResponse(
        UUID id,
        LocalDate disposalDate,
        AssetDisposalReason reason,
        String amount,
        UUID buyerPartnerId,
        String buyerPartnerName,
        String bookValueAtDisposal,
        String gainLoss) {
}
