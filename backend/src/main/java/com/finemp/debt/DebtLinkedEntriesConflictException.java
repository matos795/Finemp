package com.finemp.debt;

/**
 * Conflito com lançamentos vinculados (#772): vínculo duplicado, ou alteração do acordo
 * enquanto a regeneração dos lançamentos em aberto (referência: gerarParcelasDiv) não
 * existe. Fail-closed provisório, não regra de negócio.
 */
public class DebtLinkedEntriesConflictException extends RuntimeException {

    public enum Reason {
        ENTRY_ALREADY_LINKED,
        AGREEMENT_HAS_LINKED_ENTRIES
    }

    private final Reason reason;

    public DebtLinkedEntriesConflictException(Reason reason) {
        super(reason.name());
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
