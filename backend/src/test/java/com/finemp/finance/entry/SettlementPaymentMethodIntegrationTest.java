package com.finemp.finance.entry;

import com.finemp.TestcontainersConfiguration;
import com.finemp.access.*;
import com.finemp.administration.OrganizationAccessDeniedException;
import com.finemp.administration.SaasResourceNotFoundException;
import com.finemp.company.*;
import com.finemp.finance.bank.*;
import com.finemp.finance.category.*;
import com.finemp.finance.reporting.ReceivedPaymentsByMethodService;
import com.finemp.finance.reporting.ReceivedPaymentsByMethodService.Basis;
import com.finemp.security.UserAccountPrincipal;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * #717 (decisão B da #714): a forma planejada fica no lançamento; a forma efetiva
 * (settlementPaymentMethod) pertence à baixa e nunca sobrescreve a planejada.
 */
@SpringBootTest(properties={"finemp.finance.entries.enabled=true","finemp.finance.entries.commands.enabled=true","finemp.finance.catalog.enabled=true"})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class SettlementPaymentMethodIntegrationTest {
    @Autowired EntrySettlementCommandService settlements;@Autowired FinancialEntryCommandService creator;@Autowired FinancialEntryRepository entries;
    @Autowired ReceivedPaymentsByMethodService report;@Autowired EntryDeletionCommandService deletions;
    @Autowired CompanyRepository companies;@Autowired UserAccountRepository users;@Autowired CompanyAccessGrantRepository grants;
    @Autowired BankAccountRepository banks;@Autowired FinancialCategoryRepository categories;@Autowired JdbcTemplate jdbc;@Autowired MockMvc mvc;

    Company owner,other;UserAccount manager,viewer,otherManager;UUID bank,category,otherBank,otherCategory;
    final LocalDate due=LocalDate.of(2026,7,5),paid=LocalDate.of(2026,7,10);
    final List<UUID> userIds=new ArrayList<>();

    @BeforeEach void prepare() {
        owner=companies.saveAndFlush(new Company("Synthetic Settlement Method Owner","81818181000181"));
        other=companies.saveAndFlush(new Company("Synthetic Settlement Method Other","82828282000182"));
        manager=account("Manager");viewer=account("Viewer");otherManager=account("Other");
        grant(manager,owner,CompanyPermission.FINANCIAL_ENTRY_MANAGE);grant(viewer,owner,CompanyPermission.FINANCIAL_ENTRY_VIEW);grant(otherManager,other,CompanyPermission.FINANCIAL_ENTRY_MANAGE);
        bank=bank(owner);category=category(owner);otherBank=bank(other);otherCategory=category(other);
    }
    @AfterEach void clean() {
        for(var company:List.of(owner,other)) {
            for(var table:List.of("financial_entry_events","financial_entry_command_receipts","financial_entry_command_keys","financial_entries",
                    "financial_bank_accounts","financial_categories"))jdbc.update("DELETE FROM "+table+" WHERE company_id=?",company.getId());
            jdbc.update("DELETE FROM financial_categories WHERE company_id=?",company.getId());
            jdbc.update("DELETE FROM company_access_grant_permissions WHERE company_access_grant_id IN (SELECT id FROM company_access_grants WHERE company_id=?)",company.getId());
            jdbc.update("DELETE FROM company_access_grants WHERE company_id=?",company.getId());jdbc.update("DELETE FROM companies WHERE id=?",company.getId());
        }
        for(var id:userIds)jdbc.update("DELETE FROM user_accounts WHERE id=?",id);
    }

    @Test void boletoPlannedPixSettledKeepsBoletoOnTheEntryAndReportsPixAsReceived() {
        var id=income("Boleto","100.00");
        settle(id,0,"100.00","Pix");

        var row=entries.findById(id).orElseThrow();
        assertThat(row.getValues().paymentMethod()).isEqualTo("Boleto");
        assertThat(row.getSettlementPaymentMethod()).isEqualTo("Pix");
        assertThat(jdbc.queryForObject("SELECT settlement_payment_method FROM financial_entries WHERE id=?",String.class,id)).isEqualTo("Pix");
        assertThat(jdbc.queryForObject("SELECT payment_method FROM financial_entries WHERE id=?",String.class,id)).isEqualTo("Boleto");

        var received=report.report(manager.getId(),owner.getId(),paid.withDayOfMonth(1),paid.withDayOfMonth(31),Basis.RECEIVED);
        assertThat(received.methods()).extracting(ReceivedPaymentsByMethodService.MethodTotal::paymentMethod).containsExactly("Pix");
        assertThat(received.totalAmount()).isEqualByComparingTo("100.00");
    }

    @Test void openIncomeStillGroupsByThePlannedMethodByDueDateAndNominalAmount() {
        income("Boleto","70.00");income("Pix","30.00");
        var settledId=income("Boleto","500.00");settle(settledId,0,"500.00","Pix");

        var open=report.report(viewer.getId(),owner.getId(),due.withDayOfMonth(1),due.withDayOfMonth(31),Basis.OPEN);

        assertThat(open.basis()).isEqualTo(Basis.OPEN);
        assertThat(open.methods()).extracting(ReceivedPaymentsByMethodService.MethodTotal::paymentMethod).containsExactly("Boleto","Pix");
        assertThat(open.methods().get(0).totalAmount()).isEqualByComparingTo("70.00");
        assertThat(open.totalCount()).isEqualTo(2);
        assertThat(open.totalAmount()).isEqualByComparingTo("100.00");
    }

    @Test void historicalOrUninformedSettlementStaysUnknownAndNeverBorrowsThePlannedMethod() {
        var historical=income("Boleto","40.00");
        // Baixa anterior à #717: só data/valor/conta, sem forma efetiva.
        jdbc.update("UPDATE financial_entries SET payment_date=?,version=version+1 WHERE id=?",paid,historical);
        var uninformed=income("Boleto","60.00");
        settle(uninformed,0,"60.00",null);

        assertThat(entries.findById(historical).orElseThrow().getSettlementPaymentMethod()).isNull();
        assertThat(entries.findById(uninformed).orElseThrow().getSettlementPaymentMethod()).isNull();
        var received=report.report(manager.getId(),owner.getId(),paid.withDayOfMonth(1),paid.withDayOfMonth(31),Basis.RECEIVED);
        // Desconhecida fica como forma ausente (null), somada e contada; nunca vira "Boleto".
        assertThat(received.methods()).singleElement().satisfies(method -> {
            assertThat(method.paymentMethod()).isNull();
            assertThat(method.paymentCount()).isEqualTo(2);
            assertThat(method.totalAmount()).isEqualByComparingTo("100.00");
        });
    }

    @Test void reversalClearsTheEffectiveMethodKeepsThePlannedOneAndANewSettlementRecordsItsOwn() {
        var id=income("Boleto","100.00");
        var first=settle(id,0,"100.00","Pix");
        var reversed=settlements.reverse(manager.getId(),owner.getId(),UUID.randomUUID(),id,first.version());

        var afterReversal=entries.findById(id).orElseThrow();
        assertThat(afterReversal.getValues().paymentDate()).isNull();
        assertThat(afterReversal.getSettlementPaymentMethod()).isNull();
        assertThat(afterReversal.getValues().paymentMethod()).isEqualTo("Boleto");
        // O evento do estorno guarda a forma efetiva desfeita no "antes".
        assertThat(jdbc.queryForObject("SELECT before_state::jsonb->>'settlementPaymentMethod' FROM financial_entry_events WHERE entry_id=? AND action='SETTLEMENT_REVERSED'",String.class,id)).isEqualTo("Pix");
        assertThat(jdbc.queryForObject("SELECT after_state::jsonb->>'settlementPaymentMethod' FROM financial_entry_events WHERE entry_id=? AND action='SETTLEMENT_REVERSED'",String.class,id)).isNull();

        settle(id,reversed.version(),"100.00","Cartão de débito");
        var resettled=entries.findById(id).orElseThrow();
        assertThat(resettled.getSettlementPaymentMethod()).isEqualTo("Cartão de débito");
        assertThat(resettled.getValues().paymentMethod()).isEqualTo("Boleto");
        assertThat(jdbc.queryForObject("SELECT after_state::jsonb->>'settlementPaymentMethod' FROM financial_entry_events WHERE entry_id=? AND action='SETTLED' ORDER BY occurred_at DESC LIMIT 1",String.class,id)).isEqualTo("Cartão de débito");
    }

    @Test void editingAPaidEntryKeepsTheEffectiveMethodAndEditingThePlannedOneNeverTouchesIt() {
        var id=income("Boleto","100.00");
        var settled=settle(id,0,"100.00","Pix");
        var current=entries.findById(id).orElseThrow().getValues();
        creator.update(manager.getId(),owner.getId(),UUID.randomUUID(),id,settled.version(),new FinancialEntryCommandData(FinancialDirection.INCOME,"Synthetic income edited",
                current.nominalAmount(),current.documentDate(),current.entryDate(),current.competence(),current.dueDate(),current.paymentDate(),current.bankAccountId(),
                current.categoryId(),null,null,null,"Transferência","SYNTHETIC",""));

        var row=entries.findById(id).orElseThrow();
        assertThat(row.getValues().paymentMethod()).isEqualTo("Transferência");
        assertThat(row.getSettlementPaymentMethod()).isEqualTo("Pix");
    }

    @Test void deletingAPaidEntryKeepsItsEffectiveMethodInTheDeletionAudit() {
        var id=income("Boleto","100.00");
        var settled=settle(id,0,"100.00","Pix");
        deletions.delete(manager.getId(),owner.getId(),UUID.randomUUID(),id,settled.version());
        assertThat(jdbc.queryForObject("SELECT before_state::jsonb->>'settlementPaymentMethod' FROM financial_entry_events WHERE entry_id=? AND action='DELETED'",String.class,id)).isEqualTo("Pix");
        assertThat(jdbc.queryForObject("SELECT before_state::jsonb->>'paymentMethod' FROM financial_entry_events WHERE entry_id=? AND action='DELETED'",String.class,id)).isEqualTo("Boleto");
    }

    @Test void databaseRejectsAnEffectiveMethodWithoutPayment() {
        var id=income("Boleto","10.00");
        assertThatThrownBy(()->jdbc.update("UPDATE financial_entries SET settlement_payment_method='Pix' WHERE id=?",id))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test void otherCompanyCannotSettleReadOrReportTheEffectiveMethodAndViewersCannotSettle() {
        var id=income("Boleto","100.00");
        assertThatThrownBy(()->settlements.settle(otherManager.getId(),owner.getId(),UUID.randomUUID(),id,0L,data("100.00","Pix")))
                .isInstanceOf(OrganizationAccessDeniedException.class);
        assertThatThrownBy(()->settlements.settle(otherManager.getId(),other.getId(),UUID.randomUUID(),id,0L,data("100.00","Pix")))
                .isInstanceOf(SaasResourceNotFoundException.class);
        assertThatThrownBy(()->settlements.settle(viewer.getId(),owner.getId(),UUID.randomUUID(),id,0L,data("100.00","Pix")))
                .isInstanceOf(OrganizationAccessDeniedException.class);
        assertThatThrownBy(()->report.report(otherManager.getId(),owner.getId(),paid,paid,Basis.RECEIVED)).isInstanceOf(OrganizationAccessDeniedException.class);
        assertThat(entries.findById(id).orElseThrow().getSettlementPaymentMethod()).isNull();

        settle(id,0,"100.00","Pix");
        var foreign=creator.create(otherManager.getId(),other.getId(),UUID.randomUUID(),new FinancialEntryCommandData(FinancialDirection.INCOME,"Synthetic foreign income",
                new BigDecimal("900.00"),due,due,YearMonth.from(due),due,null,otherBank,otherCategory,null,null,null,"Boleto","SYNTHETIC","")).entryId();
        settlements.settle(otherManager.getId(),other.getId(),UUID.randomUUID(),foreign,0L,new EntrySettlementData(paid,new BigDecimal("900.00"),otherBank,"Dinheiro"));
        var received=report.report(manager.getId(),owner.getId(),paid,paid,Basis.RECEIVED);
        assertThat(received.methods()).extracting(ReceivedPaymentsByMethodService.MethodTotal::paymentMethod).containsExactly("Pix");
    }

    @Test void auditEventsCarryOnlyTheMethodNameAndReplayIsIdempotentPerMethod() {
        var id=income("Boleto","100.00");var key=UUID.randomUUID();
        var receipt=settlements.settle(manager.getId(),owner.getId(),key,id,0L,data("100.00","Pix"));
        assertThat(settlements.settle(manager.getId(),owner.getId(),key,id,0L,data("100.00","Pix"))).isEqualTo(receipt);
        // Mesma chave com outra forma efetiva é outro comando: conflito, sem nova baixa.
        assertThatThrownBy(()->settlements.settle(manager.getId(),owner.getId(),key,id,0L,data("100.00","Dinheiro"))).isInstanceOf(FinancialEntryCommandConflictException.class);
        var after=jdbc.queryForObject("SELECT after_state FROM financial_entry_events WHERE entry_id=? AND action='SETTLED'",String.class,id);
        assertThat(after).contains("\"settlementPaymentMethod\":\"Pix\"").contains("\"paymentMethod\":\"Boleto\"");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM financial_entry_events WHERE entry_id=? AND action='SETTLED'",Long.class,id)).isEqualTo(1);
    }

    @Test void httpSettlementAcceptsTheEffectiveMethodAndTheEntryAndReportExposeIt() throws Exception {
        var id=income("Boleto","100.00");
        var principal=user(new UserAccountPrincipal(manager));
        mvc.perform(post("/api/companies/{c}/financial-entries/{e}/settlements",owner.getId(),id).with(principal).with(csrf())
                .header("Idempotency-Key",UUID.randomUUID()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedVersion\":0,\"values\":{\"paymentDate\":\"2026-07-10\",\"paidAmount\":\"100.00\",\"bankAccountId\":\""+bank+"\",\"settlementPaymentMethod\":\"Pix\"}}"))
            .andExpect(status().isOk());
        mvc.perform(get("/api/companies/{c}/financial-entries/{e}",owner.getId(),id).with(principal))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.values.paymentMethod").value("Boleto"))
            .andExpect(jsonPath("$.settlementPaymentMethod").value("Pix"));
        mvc.perform(get("/api/companies/{c}/financial-reports/received-by-method",owner.getId()).with(principal)
                .param("from","2026-07-01").param("to","2026-07-31"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.basis").value("RECEIVED"))
            .andExpect(jsonPath("$.methods[0].paymentMethod").value("Pix"));
        mvc.perform(get("/api/companies/{c}/financial-reports/received-by-method",owner.getId()).with(principal)
                .param("from","2026-07-01").param("to","2026-07-31").param("basis","OPEN"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.basis").value("OPEN"))
            .andExpect(jsonPath("$.methods").isEmpty());
        // Corpo antigo, sem o campo, continua aceito; campo desconhecido continua recusado; texto longo demais é inválido.
        var other=income("Boleto","10.00");
        mvc.perform(post("/api/companies/{c}/financial-entries/{e}/settlements",owner.getId(),other).with(principal).with(csrf())
                .header("Idempotency-Key",UUID.randomUUID()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedVersion\":0,\"values\":{\"paymentDate\":\"2026-07-10\",\"paidAmount\":\"10.00\",\"bankAccountId\":\""+bank+"\",\"settlementPaymentMethod\":\""+"x".repeat(81)+"\"}}"))
            .andExpect(status().isBadRequest());
        mvc.perform(post("/api/companies/{c}/financial-entries/{e}/settlements",owner.getId(),other).with(principal).with(csrf())
                .header("Idempotency-Key",UUID.randomUUID()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedVersion\":0,\"values\":{\"paymentDate\":\"2026-07-10\",\"paidAmount\":\"10.00\",\"bankAccountId\":\""+bank+"\"}}"))
            .andExpect(status().isOk());
        mvc.perform(get("/api/companies/{c}/financial-entries/{e}",owner.getId(),other).with(principal))
            .andExpect(jsonPath("$.settlementPaymentMethod").doesNotExist());
        mvc.perform(get("/api/companies/{c}/financial-reports/received-by-method",owner.getId()).with(principal)
                .param("from","2026-07-01").param("to","2026-07-31").param("basis","SOMETHING"))
            .andExpect(status().isBadRequest());
    }

    UUID income(String plannedMethod,String amount) {
        return creator.create(manager.getId(),owner.getId(),UUID.randomUUID(),new FinancialEntryCommandData(FinancialDirection.INCOME,"Synthetic income",
                new BigDecimal(amount),due,due,YearMonth.from(due),due,null,bank,category,null,null,null,plannedMethod,"SYNTHETIC","")).entryId();
    }
    FinancialEntryCommandReceipt settle(UUID id,long version,String amount,String method) {
        return settlements.settle(manager.getId(),owner.getId(),UUID.randomUUID(),id,version,data(amount,method));
    }
    EntrySettlementData data(String amount,String method) {return new EntrySettlementData(paid,new BigDecimal(amount),bank,method);}
    UserAccount account(String label) {var account=users.saveAndFlush(new UserAccount("Synthetic Settlement Method "+label,UUID.randomUUID()+"@example.invalid","hash"));userIds.add(account.getId());return account;}
    void grant(UserAccount account,Company company,CompanyPermission permission) {grants.saveAndFlush(new CompanyAccessGrant(account,company,CompanyAccessRole.CUSTOM,CostCenterScope.ALL,Set.of(permission)));}
    UUID bank(Company company) {return banks.saveAndFlush(new BankAccount(company,"Synthetic Bank",BankAccountType.CASH,BigDecimal.ZERO,due,true)).getId();}
    UUID category(Company company) {var group=categories.saveAndFlush(FinancialCategory.group(company,FinancialDirection.INCOME,1,"Synthetic Income Group"));return categories.saveAndFlush(FinancialCategory.subcategory(group,1,"Synthetic Income")).getId();}
}
