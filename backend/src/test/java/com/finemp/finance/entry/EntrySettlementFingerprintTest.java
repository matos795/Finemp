package com.finemp.finance.entry;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class EntrySettlementFingerprintTest {
    final UUID company=UUID.randomUUID(),actor=UUID.randomUUID(),entry=UUID.randomUUID(),bank=UUID.randomUUID();
    final LocalDate date=LocalDate.of(2026,7,10);
    @Test void equivalentCanonicalAmountsMustProduceTheSameStableFingerprint() {
        var first=hash(company,actor,entry,0,date,"1.2300",bank);
        assertThat(first).matches("[a-f0-9]{64}").isEqualTo(hash(company,actor,entry,0,date,"1.23",bank));
    }
    @Test void everyIntentAndSecurityContextFieldMustParticipateInTheFingerprint() {
        var baseline=hash(company,actor,entry,0,date,"1.23",bank);
        assertThat(List.of(hash(UUID.randomUUID(),actor,entry,0,date,"1.23",bank),hash(company,UUID.randomUUID(),entry,0,date,"1.23",bank),
                hash(company,actor,UUID.randomUUID(),0,date,"1.23",bank),hash(company,actor,entry,1,date,"1.23",bank),
                hash(company,actor,entry,0,date.plusDays(1),"1.23",bank),hash(company,actor,entry,0,date,"1.24",bank),
                hash(company,actor,entry,0,date,"1.23",UUID.randomUUID()))).doesNotContain(baseline).doesNotHaveDuplicates();
    }
    @Test void reversalMustHaveItsOwnActionIdentityAndExpectedVersion() {
        var reversal=EntrySettlementFingerprint.reversal(company,actor,entry,0);
        assertThat(reversal).matches("[a-f0-9]{64}").isEqualTo(EntrySettlementFingerprint.reversal(company,actor,entry,0));
        assertThat(reversal).isNotEqualTo(EntrySettlementFingerprint.reversal(company,actor,entry,1));
        assertThat(reversal).isNotEqualTo(hash(company,actor,entry,0,date,"1.23",bank));
    }
    // #717: comandos sem forma efetiva mantêm exatamente a impressão digital anterior (replays já gravados continuam válidos).
    @Test void settlementWithoutEffectiveMethodKeepsTheLegacyFingerprintAndTheMethodChangesIt() throws Exception {
        var legacy=legacy(company,actor,entry,0,date,"1.23",bank);
        assertThat(hash(company,actor,entry,0,date,"1.23",bank)).isEqualTo(legacy);
        assertThat(EntrySettlementFingerprint.settlement(company,actor,entry,0,new EntrySettlementData(date,new BigDecimal("1.23"),bank,"  ")))
                .as("vazio = não informado").isEqualTo(legacy);
        var pix=EntrySettlementFingerprint.settlement(company,actor,entry,0,new EntrySettlementData(date,new BigDecimal("1.23"),bank,"Pix"));
        var cash=EntrySettlementFingerprint.settlement(company,actor,entry,0,new EntrySettlementData(date,new BigDecimal("1.23"),bank,"Dinheiro"));
        assertThat(List.of(legacy,pix,cash)).doesNotHaveDuplicates();
    }
    /** Algoritmo da impressão digital antes da #717, reproduzido para provar compatibilidade. */
    static String legacy(UUID company,UUID actor,UUID entry,long version,LocalDate date,String amount,UUID bank) throws Exception {
        var bytes=new java.io.ByteArrayOutputStream();var out=new java.io.DataOutputStream(bytes);
        for(Object value:new Object[]{"FINEMP_ENTRY_SETTLEMENT_COMMAND_V1",company,actor,entry,version,EntryCommandAction.SETTLED,date,new BigDecimal(amount).toPlainString(),bank}) {
            var encoded=value.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);out.writeInt(encoded.length);out.write(encoded);
        }
        return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes.toByteArray()));
    }
    String hash(UUID company,UUID actor,UUID entry,long version,LocalDate date,String amount,UUID bank) {
        return EntrySettlementFingerprint.settlement(company,actor,entry,version,new EntrySettlementData(date,new BigDecimal(amount),bank));
    }
}
