package com.finemp.contracts;

/**
 * Caso sem regra homologada (#748, PONTO ABERTO): contrato que inicia em dezembro do ano
 * da competência. A semântica documentada e o código legado divergem; o cálculo recusa
 * em vez de escolher silenciosamente.
 */
public class ContractThirteenthFeePolicyPendingException extends IllegalStateException {

    public ContractThirteenthFeePolicyPendingException() {
        super("Regra do 13º para contrato iniciado em dezembro pendente de decisão (#748).");
    }
}
