package com.finemp.contracts;

import java.util.UUID;
import org.springframework.stereotype.Component;

/** Contrato com ocorrências geradas mantém o parceiro: o histórico de cobrança não muda de cliente. */
@Component
public class BillingOccurrenceContractPartnerChangeGuard implements ContractPartnerChangeGuard {

    private final BillingOccurrenceRepository occurrences;

    public BillingOccurrenceContractPartnerChangeGuard(BillingOccurrenceRepository occurrences) {
        this.occurrences = occurrences;
    }

    @Override
    public boolean blocksPartnerChange(UUID companyId, UUID contractId) {
        return occurrences.existsByCompanyIdAndContractId(companyId, contractId);
    }
}
