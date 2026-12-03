package com.finemp.finance.entry;

import java.math.*;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Already canonical positive cents, not a raw-capture or legacy rounding policy.
 * {@code settlementPaymentMethod} é a forma efetiva da baixa (#717); null quando o fluxo não a informa.
 */
public record EntrySettlementData(LocalDate paymentDate,BigDecimal paidAmount,UUID bankAccountId,String settlementPaymentMethod) {
    /** Baixa sem forma efetiva informada (fica desconhecida; nunca herda a forma planejada). */
    public EntrySettlementData(LocalDate paymentDate,BigDecimal paidAmount,UUID bankAccountId) {this(paymentDate,paidAmount,bankAccountId,null);}
    public EntrySettlementData {
        if(paymentDate==null || paymentDate.getYear()<1 || paymentDate.getYear()>9999 || bankAccountId==null || paidAmount==null || paidAmount.signum()<=0)throw invalid();
        try {
            var compact=paidAmount.stripTrailingZeros();
            if(compact.scale()>2 || (long)compact.precision()-compact.scale()>17)throw invalid();
            paidAmount=compact.setScale(2,RoundingMode.UNNECESSARY);
        }catch(ArithmeticException invalid) {throw invalid();}
        if(settlementPaymentMethod!=null) {
            settlementPaymentMethod=settlementPaymentMethod.trim();
            if(settlementPaymentMethod.isEmpty())settlementPaymentMethod=null;
            else if(settlementPaymentMethod.length()>80)throw invalid();
        }
    }
    private static IllegalArgumentException invalid() {return new IllegalArgumentException("Dados canônicos de baixa inválidos.");}
    @Override public String toString() {return "EntrySettlementData[redacted]";}
}
