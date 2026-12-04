package com.finemp.assets;

import java.time.LocalDate;
import java.util.UUID;

/** Comando de baixa: valor em texto decimal exato (sem double). */
public record AssetDisposalRequest(
        Long expectedVersion,
        LocalDate disposalDate,
        AssetDisposalReason reason,
        String amount,
        UUID buyerPartnerId) {
}
