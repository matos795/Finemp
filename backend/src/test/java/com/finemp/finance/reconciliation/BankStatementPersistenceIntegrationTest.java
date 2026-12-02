package com.finemp.finance.reconciliation;

import com.finemp.TestcontainersConfiguration;
import com.finemp.access.*;
import com.finemp.administration.*;
import com.finemp.accountingfirm.*;
import com.finemp.client.*;
import com.finemp.company.*;
import com.finemp.finance.bank.*;
import com.finemp.finance.category.*;
import com.finemp.finance.entry.*;
import com.finemp.finance.partner.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.*;
import org.springframework.data.domain.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(properties={"finemp.finance.catalog.enabled=true","finemp.finance.statement-import.enabled=true","finemp.finance.statement-candidates.enabled=true","finemp.finance.statement-read.enabled=true","finemp.finance.aging.enabled=true","finemp.finance.open-titles.enabled=true","finemp.finance.monthly-cash.enabled=true","finemp.finance.daily-cash.enabled=true","finemp.finance.statement-actions.enabled=true","finemp.finance.entries.enabled=true","finemp.finance.entries.commands.enabled=true"})
@org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@org.springframework.test.context.TestPropertySource(properties={"finemp.finance.presentation.enabled=true","finemp.finance.operational-dre.enabled=true"})
class BankStatementPersistenceIntegrationTest {
    @Autowired BusinessPartnerRepository partners;
    @Autowired com.finemp.finance.reporting.OperationalDreMonthlyReadService operationalDre;
    @Autowired com.finemp.finance.reporting.OperationalDreEffectReadService dreEffects;
    @Autowired com.finemp.finance.reporting.CashTitlesReadService cashTitles;
    @Autowired com.finemp.finance.reporting.FinancialPresentationSnapshotService presentation;
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean(name="dailyCashTotalsService")
    com.finemp.finance.reporting.DailyCashTotalsService dailySnapshotProbe;
    @Autowired EntrySettlementCommandService settlements;
    @Autowired EntryDeletionCommandService deletions;
    @Autowired FinancialEntryCommandService entryCommands;
    @Autowired EntryWriteTransactionGuard entryGuard;
    @Autowired BankStatementItemRepository statements;@Autowired BankAccountRepository banks;@Autowired BankAccountService bankService;
    @Autowired FinancialEntryRepository entries;@Autowired FinancialCategoryRepository categories;@Autowired CompanyRepository companies;@Autowired ClientRepository clients;@Autowired AccountingFirmRepository firms;@Autowired UserAccountRepository users;@Autowired CompanyAccessGrantRepository grants;
    @Autowired @org.springframework.beans.factory.annotation.Qualifier("financialStatementBankReferences") BankAccountReferenceGuard guard;
    @Autowired JdbcTemplate jdbc;@Autowired PlatformTransactionManager transactions;@Autowired StatementImportCommandService imports;@Autowired StatementCandidateReadService candidates;@Autowired StatementItemReadService statementReads;@Autowired StatementIgnoreCommandService ignores;@Autowired StatementReconciliationCommandService reconciliations;@Autowired com.finemp.finance.reporting.OpenTitlesAgingService aging;@Autowired com.finemp.finance.reporting.OpenTitlesReadService openTitles;@Autowired com.finemp.finance.reporting.MonthlyCashTotalsService monthly;@Autowired com.finemp.finance.reporting.DailyCashTotalsService daily;@Autowired org.springframework.test.web.servlet.MockMvc mvc;
    Company owner,other;BankAccount bank,second,foreignBank;FinancialEntry entry,foreignEntry;UserAccount actor;final List<UUID> firmIds=new ArrayList<>(),clientIds=new ArrayList<>();final Map<UUID,UUID> categoryIds=new HashMap<>();
    @BeforeEach void prepare(){
        owner=company("Owner","70707070000170");other=company("Other","80808080000180");actor=users.saveAndFlush(new UserAccount("Synthetic Statement Actor",UUID.randomUUID()+"@example.invalid","hash"));
        grants.saveAndFlush(new CompanyAccessGrant(actor,owner,CompanyAccessRole.CUSTOM,CostCenterScope.ALL,Set.of(CompanyPermission.BANK_ACCOUNT_MANAGE,CompanyPermission.FINANCIAL_ENTRY_MANAGE)));
        bank=bank(owner,"Primary");second=bank(owner,"Secondary");foreignBank=bank(other,"Foreign");entry=entry(owner,bank);foreignEntry=entry(other,foreignBank);
    }
    @AfterEach void cleanup(){
        for(var company:List.of(owner,other)){
            for(var table:List.of("financial_statement_action_receipts","financial_statement_import_receipts","financial_bank_statement_items","financial_entry_events","financial_entry_command_receipts","financial_entry_command_keys","financial_entries","business_partners","operational_result_centers","financial_periods","financial_bank_accounts","financial_categories","access_audit_events"))jdbc.update("DELETE FROM "+table+" WHERE company_id=?",company.getId());
            jdbc.update("DELETE FROM company_access_grant_permissions WHERE company_access_grant_id IN (SELECT id FROM company_access_grants WHERE company_id=?)",company.getId());jdbc.update("DELETE FROM company_access_grants WHERE company_id=?",company.getId());companies.deleteById(company.getId());
        }
        for(var id:clientIds)clients.deleteById(id);for(var id:firmIds)firms.deleteById(id);users.deleteById(actor.getId());
    }
    @Test void exactSignedValuesAndScopeMustPersistWithoutChangingBankOrEntry(){
        var row=save(owner,bank,value("-12.34","Tarifa","FIT-1"));var loaded=statements.findByIdAndCompanyId(row.getId(),owner.getId()).orElseThrow();
        assertThat(loaded.getValues().signedAmount()).isEqualTo(new BigDecimal("-12.34"));assertThat(loaded.getStatus()).isEqualTo(StatementStatus.PENDING);assertThat(loaded.getLinkedEntryId()).isNull();assertThat(loaded.getVersion()).isZero();
        assertThat(statements.findByIdAndCompanyId(row.getId(),other.getId())).isEmpty();assertThat(statements.findByCompanyIdAndBankAccountId(other.getId(),bank.getId(),PageRequest.of(0,10))).isEmpty();
        assertThat(entries.findById(entry.getId()).orElseThrow().getValues().nominalAmount()).isEqualByComparingTo("1");assertThat(banks.findById(bank.getId()).orElseThrow().getOpeningBalance()).isEqualByComparingTo("0");
    }
    @Test void identityMustDeduplicateWithinTheSameAccountButNotOtherAccountsOrCompanies(){
        var initial=save(owner,bank,value("1","First","FIT-1"));
        assertThat(statements.existsByCompanyIdAndBankAccountIdAndIdentityKey(owner.getId(),bank.getId(),initial.getIdentityKey())).isTrue();
        assertThatThrownBy(()->save(owner,bank,value("2","Different","FIT-1"))).isInstanceOf(DataIntegrityViolationException.class);
        save(owner,second,value("2","Different","FIT-1"));save(other,foreignBank,value("2","Different","FIT-1"));
        var firstFallback=save(owner,bank,value("-1.20","TÁXÍ", ""));var secondFallback=save(owner,bank,value("-1.2"," taxi ", ""));
        assertThat(firstFallback.getIdentityKey()).isEqualTo(secondFallback.getIdentityKey());assertThat(firstFallback.getId()).isNotEqualTo(secondFallback.getId());
        assertThat(statements.count()).isEqualTo(5);
    }
    @Test void physicalReferencesAndUniqueLinkMustRejectCrossCompanyAndDuplicateReconciliation(){
        var first=save(owner,bank,value("1","First","F1"));var secondRow=save(owner,bank,value("2","Second","F2"));
        assertThatThrownBy(()->new BankStatementItem(owner,foreignBank,value("3","Foreign","F3"),actor.getId())).isInstanceOf(IllegalArgumentException.class);
        fails("UPDATE financial_bank_statement_items SET bank_account_id=? WHERE id=?",foreignBank.getId(),first.getId());
        fails("UPDATE financial_bank_statement_items SET status='RECONCILED',linked_entry_id=? WHERE id=?",foreignEntry.getId(),first.getId());
        jdbc.update("UPDATE financial_bank_statement_items SET status='RECONCILED',linked_entry_id=? WHERE id=?",entry.getId(),first.getId());
        fails("UPDATE financial_bank_statement_items SET status='RECONCILED',linked_entry_id=? WHERE id=?",entry.getId(),secondRow.getId());
        assertThat(statements.findById(secondRow.getId()).orElseThrow().getStatus()).isEqualTo(StatementStatus.PENDING);
    }
    @Test void bankReferenceMustRemainProtectedWithoutAStatementFeatureFlag(){
        var row=save(owner,bank,value("1","First","F1"));assertThat(guard.hasReferences(owner.getId(),bank.getId())).isTrue();assertThat(guard.hasReferences(other.getId(),bank.getId())).isFalse();
        assertThat(bankService.delete(actor.getId(),owner.getId(),bank.getId(),0L).action()).isEqualTo(BankAccountService.DeleteAction.DEACTIVATED);assertThat(statements.findById(row.getId())).isPresent();
    }
    @Test void databaseMustRejectInconsistentStateBadAmountAndStaleDeletion(){
        var row=save(owner,bank,value("1","First","F1"));
        for(var clause:List.of("status='RECONCILED'","linked_entry_id='"+entry.getId()+"'::uuid","signed_amount=0","signed_amount='NaN'","version=-1","identity_key='invalid'"))
            fails("UPDATE financial_bank_statement_items SET "+clause+" WHERE id=?",row.getId());
        jdbc.update("UPDATE financial_bank_statement_items SET version=version+1 WHERE id=?",row.getId());assertThatThrownBy(()->statements.delete(row)).isInstanceOf(OptimisticLockingFailureException.class);assertThat(statements.findById(row.getId())).isPresent();
    }
    @Test void concurrentIdenticalIdentityMustPersistExactlyOneItem()throws Exception{
        var pool=Executors.newFixedThreadPool(2);var start=new CountDownLatch(1);
        try{Callable<Boolean> task=()->{if(!start.await(5,TimeUnit.SECONDS))throw new IllegalStateException("Barrier");try{save(owner,bank,value("1","First","F1"));return true;}catch(DataIntegrityViolationException expected){return false;}};var a=pool.submit(task);var b=pool.submit(task);start.countDown();assertThat(List.of(a.get(15,TimeUnit.SECONDS),b.get(15,TimeUnit.SECONDS))).containsExactlyInAnyOrder(true,false);assertThat(statements.count()).isEqualTo(1);}finally{start.countDown();pool.shutdownNow();}
    }
    @Test void concurrentSimilarMovementsWithoutFitidMustBothRemainAvailable()throws Exception{
        var pool=Executors.newFixedThreadPool(2);var start=new CountDownLatch(1);
        try{Callable<UUID> task=()->{if(!start.await(5,TimeUnit.SECONDS))throw new IllegalStateException("Barrier");return save(owner,bank,value("1","Synthetic recurring debit","")).getId();};var a=pool.submit(task);var b=pool.submit(task);start.countDown();assertThat(List.of(a.get(15,TimeUnit.SECONDS),b.get(15,TimeUnit.SECONDS))).doesNotHaveDuplicates();assertThat(statements.count()).isEqualTo(2);}finally{start.countDown();pool.shutdownNow();}
    }
    @Test void importReceiptMustRemainScopedUniqueAndProtectTheBank(){
        var command=UUID.randomUUID();receipt(owner,bank,command);
        assertThat(guard.hasReferences(owner.getId(),bank.getId())).isTrue();assertThat(guard.hasReferences(other.getId(),bank.getId())).isFalse();
        assertThatThrownBy(()->receipt(owner,bank,command)).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(()->receipt(owner,foreignBank,UUID.randomUUID())).isInstanceOf(DataIntegrityViolationException.class);
        receipt(other,foreignBank,command);
        assertThat(bankService.delete(actor.getId(),owner.getId(),bank.getId(),0L).action()).isEqualTo(BankAccountService.DeleteAction.DEACTIVATED);
    }
    @Test void importReceiptAndMovementsRollBackTogether(){
        var command=UUID.randomUUID();
        assertThatThrownBy(()->new TransactionTemplate(transactions).execute(status->{receipt(owner,bank,command);save(owner,bank,value("1","Synthetic rollback","rollback"));throw new IllegalStateException("synthetic rollback");})).isInstanceOf(IllegalStateException.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM financial_statement_import_receipts WHERE company_id=?",Long.class,owner.getId())).isZero();assertThat(statements.count()).isZero();
    }
    @Test void concurrentSameImportReceiptHasExactlyOneWinner()throws Exception{
        var command=UUID.randomUUID();var pool=Executors.newFixedThreadPool(2);var start=new CountDownLatch(1);
        try{Callable<Boolean> task=()->{if(!start.await(5,TimeUnit.SECONDS))throw new IllegalStateException("Barrier");try{receipt(owner,bank,command);return true;}catch(DataIntegrityViolationException expected){return false;}};var a=pool.submit(task);var b=pool.submit(task);start.countDown();assertThat(List.of(a.get(15,TimeUnit.SECONDS),b.get(15,TimeUnit.SECONDS))).containsExactlyInAnyOrder(true,false);}finally{start.countDown();pool.shutdownNow();}
    }
    @Test void importCommandIsIdempotentScopedAndPreservesSimilarRows(){
        var command=UUID.randomUUID();var items=List.of(value("1.20","Synthetic recurring",""),value("1.20","Synthetic recurring",""));
        var first=imports.confirm(actor.getId(),owner.getId(),command,bank.getId(),items);var replay=imports.confirm(actor.getId(),owner.getId(),command,bank.getId(),items);
        assertThat(replay).isEqualTo(first);assertThat(first.itemIds()).hasSize(2).doesNotHaveDuplicates();assertThat(statements.count()).isEqualTo(2);
        assertThatThrownBy(()->imports.confirm(actor.getId(),owner.getId(),command,bank.getId(),List.of(value("2","Different","")))).isInstanceOf(StatementImportConflictException.class).extracting(e->((StatementImportConflictException)e).getReason()).isEqualTo(StatementImportConflictException.Reason.IDEMPOTENCY_MISMATCH);
        assertThatThrownBy(()->imports.confirm(actor.getId(),other.getId(),UUID.randomUUID(),foreignBank.getId(),items)).isInstanceOf(OrganizationAccessDeniedException.class);
        assertThatThrownBy(()->imports.confirm(actor.getId(),owner.getId(),UUID.randomUUID(),foreignBank.getId(),items)).isInstanceOf(SaasResourceNotFoundException.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM access_audit_events WHERE company_id=? AND action='FINANCIAL_STATEMENT_IMPORTED'",Long.class,owner.getId())).isEqualTo(1);
        var provenanceCommand=UUID.randomUUID();imports.confirmWithProvenance(actor.getId(),owner.getId(),provenanceCommand,bank.getId(),items,"a".repeat(64));
        assertThatThrownBy(()->imports.confirmWithProvenance(actor.getId(),owner.getId(),provenanceCommand,bank.getId(),items,"b".repeat(64))).isInstanceOf(StatementImportConflictException.class).extracting(e->((StatementImportConflictException)e).getReason()).isEqualTo(StatementImportConflictException.Reason.IDEMPOTENCY_MISMATCH);
    }
    @Test void closedPeriodAndDuplicateFitidDoNotWritePartialImport(){
        var command=UUID.randomUUID();var items=List.of(value("1","One","same"),value("2","Two","same"));
        assertThatThrownBy(()->imports.confirm(actor.getId(),owner.getId(),command,bank.getId(),items)).isInstanceOf(StatementImportConflictException.class).extracting(e->((StatementImportConflictException)e).getReason()).isEqualTo(StatementImportConflictException.Reason.DUPLICATE_FITID);
        jdbc.update("INSERT INTO financial_periods(id,company_id,period,closed,version,updated_by,updated_at) VALUES(?,?,'2026-07',true,0,?,now())",UUID.randomUUID(),owner.getId(),actor.getId());
        assertThatThrownBy(()->imports.confirm(actor.getId(),owner.getId(),command,bank.getId(),List.of(value("1","One","")))).isInstanceOf(com.finemp.finance.period.FinancialPeriodClosedException.class);
        assertThat(statements.count()).isZero();assertThat(jdbc.queryForObject("SELECT count(*) FROM financial_statement_import_receipts WHERE company_id=?",Long.class,owner.getId())).isZero();
    }
    @Test void concurrentSameImportCommandReturnsOneReceiptWithoutDuplicateMovements()throws Exception{
        var command=UUID.randomUUID();var items=List.of(value("1","Synthetic concurrent",""));var pool=Executors.newFixedThreadPool(2);var start=new CountDownLatch(1);
        try{Callable<StatementImportCommandService.Receipt> task=()->{if(!start.await(5,TimeUnit.SECONDS))throw new IllegalStateException("Barrier");return imports.confirm(actor.getId(),owner.getId(),command,bank.getId(),items);};var a=pool.submit(task);var b=pool.submit(task);start.countDown();assertThat(a.get(15,TimeUnit.SECONDS)).isEqualTo(b.get(15,TimeUnit.SECONDS));assertThat(statements.count()).isEqualTo(1);}finally{start.countDown();pool.shutdownNow();}
    }
    @Test void existingFitidAbortsAllNewRowsAndCommittedReplaySurvivesClosure(){
        save(owner,bank,value("1","Existing","fit-existing"));
        assertThatThrownBy(()->imports.confirm(actor.getId(),owner.getId(),UUID.randomUUID(),bank.getId(),List.of(value("2","New",""),value("3","Duplicate","fit-existing")))).isInstanceOf(StatementImportConflictException.class);
        assertThat(statements.count()).isEqualTo(1);assertThat(jdbc.queryForObject("SELECT count(*) FROM financial_statement_import_receipts WHERE company_id=?",Long.class,owner.getId())).isZero();
        var command=UUID.randomUUID();var items=List.of(value("5","Synthetic posted","fit-new"));var result=imports.confirm(actor.getId(),owner.getId(),command,bank.getId(),items);
        jdbc.update("INSERT INTO financial_periods(id,company_id,period,closed,version,updated_by,updated_at) VALUES(?,?,'2026-07',true,0,?,now())",UUID.randomUUID(),owner.getId(),actor.getId());
        assertThat(imports.confirm(actor.getId(),owner.getId(),command,bank.getId(),items)).isEqualTo(result);assertThat(statements.count()).isEqualTo(2);
    }
    @Test void candidatesAreScopedPaginatedAndExcludeAlreadyLinkedEntries()throws Exception{
        jdbc.update("UPDATE financial_entries SET nominal_amount=9 WHERE id=?",entry.getId());
        var statement=save(owner,bank,value("-1.00","Synthetic item","target"));var paid=entry(owner,bank);var linked=entry(owner,bank);var open=entry(owner,second);
        jdbc.update("UPDATE financial_entries SET payment_date=DATE '2026-07-01' WHERE id IN (?,?)",paid.getId(),linked.getId());
        var linkedStatement=save(owner,bank,value("-1.00","Already linked","linked"));jdbc.update("UPDATE financial_bank_statement_items SET status='RECONCILED',linked_entry_id=? WHERE id=?",linked.getId(),linkedStatement.getId());
        var first=candidates.list(actor.getId(),owner.getId(),statement.getId(),null,0,1);var next=candidates.list(actor.getId(),owner.getId(),statement.getId(),null,1,1);
        assertThat(first.totalItems()).isEqualTo(2);assertThat(first.items().getFirst().entryId()).isEqualTo(paid.getId());assertThat(next.items().getFirst().entryId()).isEqualTo(open.getId());
        assertThat(candidates.list(actor.getId(),owner.getId(),statement.getId(),StatementCandidateReadService.Status.OPEN,0,20).totalItems()).isEqualTo(1);
        assertThatThrownBy(()->candidates.list(actor.getId(),other.getId(),statement.getId(),null,0,20)).isInstanceOf(OrganizationAccessDeniedException.class);
        var route="/api/companies/"+owner.getId()+"/statement-items/"+statement.getId()+"/candidates";
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(route).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(new com.finemp.security.UserAccountPrincipal(actor))).param("size","1"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items[0].nominalAmount").value("1.00"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(route.replace(owner.getId().toString(),other.getId().toString())).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(new com.finemp.security.UserAccountPrincipal(actor))))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isForbidden());
    }
    @Test void candidateDateAndMoneyBoundariesMatchTheVerifiedMatcher(){
        jdbc.update("UPDATE financial_entries SET nominal_amount=9 WHERE id=?",entry.getId());var statement=save(owner,bank,value("-1.00","Synthetic boundaries","boundaries"));
        var paidWithin=entry(owner,bank);var paidOutside=entry(owner,bank);var amountOutside=entry(owner,bank);var openWithin=entry(owner,second);var openOutside=entry(owner,second);
        jdbc.update("UPDATE financial_entries SET payment_date=DATE '2026-07-04',actual_paid_amount=1.01 WHERE id=?",paidWithin.getId());
        jdbc.update("UPDATE financial_entries SET payment_date=DATE '2026-07-05' WHERE id=?",paidOutside.getId());
        jdbc.update("UPDATE financial_entries SET nominal_amount=1.02 WHERE id=?",amountOutside.getId());
        jdbc.update("UPDATE financial_entries SET due_date=DATE '2026-07-16' WHERE id=?",openWithin.getId());
        jdbc.update("UPDATE financial_entries SET due_date=DATE '2026-07-17' WHERE id=?",openOutside.getId());
        var rows=candidates.list(actor.getId(),owner.getId(),statement.getId(),null,0,20).items();
        assertThat(rows).extracting(StatementCandidateReadService.View::entryId).containsExactly(paidWithin.getId(),openWithin.getId());
        assertThat(rows.getFirst().actualPaidAmount()).isEqualByComparingTo("1.01");assertThat(rows.getFirst().distanceDays()).isEqualTo(3);
    }
    @Test void openTitleAgingUsesExplicitDateNominalAmountAndEightBoundaryBands()throws Exception{
        LocalDate base=LocalDate.of(2026,7,1);int[] days={0,-31,-61,-91,1,31,61,91};var created=new ArrayList<UUID>();
        for(int daysLate:days){var e=entry(owner,bank);created.add(e.getId());jdbc.update("UPDATE financial_entries SET due_date=?,nominal_amount=1.01 WHERE id=?",base.minusDays(daysLate),e.getId());}
        jdbc.update("UPDATE financial_entries SET payment_date=?,actual_paid_amount=9 WHERE id=?",base.plusDays(1),created.getFirst());
        jdbc.update("UPDATE financial_entries SET competence='2026-08' WHERE id=?",created.getLast());
        var closed=entry(owner,bank);jdbc.update("UPDATE financial_entries SET payment_date=? WHERE id=?",base,closed.getId());
        var result=aging.report(actor.getId(),owner.getId(),FinancialDirection.EXPENSE,base,com.finemp.finance.reporting.OpenTitlesAgingService.Scope.ALL);
        assertThat(result.totalCount()).isEqualTo(9);assertThat(result.totalAmount()).isEqualByComparingTo("9.08");assertThat(result.bands()).hasSize(8);
        assertThat(result.overdueCount()).isEqualTo(4);assertThat(result.overdueAmount()).isEqualByComparingTo("4.04");assertThat(result.dueWithin30Count()).isEqualTo(2);assertThat(result.dueWithin30Amount()).isEqualByComparingTo("2.01");
        var empty=aging.report(actor.getId(),owner.getId(),FinancialDirection.INCOME,base,com.finemp.finance.reporting.OpenTitlesAgingService.Scope.ALL);assertThat(empty.overdueCount()).isZero();assertThat(empty.overdueAmount()).isEqualByComparingTo("0.00");assertThat(empty.dueWithin30Amount()).isEqualByComparingTo("0.00");
        assertThat(result.bands()).allSatisfy(band->assertThat(band.count()).isGreaterThanOrEqualTo(1));
        for(var band:result.bands()){
            var detail=openTitles.list(actor.getId(),owner.getId(),FinancialDirection.EXPENSE,base,com.finemp.finance.reporting.OpenTitlesAgingService.Scope.ALL,band.band(),0,100);
            assertThat(detail.totalItems()).isEqualTo(band.count());assertThat(detail.items()).allSatisfy(row->assertThat(row.band()).isEqualTo(band.band()));
            assertThat(detail.items().stream().map(com.finemp.finance.reporting.OpenTitlesReadService.View::nominalAmount).reduce(BigDecimal.ZERO,BigDecimal::add)).isEqualByComparingTo(band.amount());
        }
        var restricted=aging.report(actor.getId(),owner.getId(),FinancialDirection.EXPENSE,base,com.finemp.finance.reporting.OpenTitlesAgingService.Scope.COMPETENCE);
        assertThat(restricted.totalCount()).isEqualTo(8);assertThat(restricted.totalAmount()).isEqualByComparingTo("8.07");
        assertThatThrownBy(()->aging.report(actor.getId(),other.getId(),FinancialDirection.EXPENSE,base,com.finemp.finance.reporting.OpenTitlesAgingService.Scope.ALL)).isInstanceOf(OrganizationAccessDeniedException.class);
        var route="/api/companies/"+owner.getId()+"/financial-reports/open-titles/aging";
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(route).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(new com.finemp.security.UserAccountPrincipal(actor))).param("direction","EXPENSE").param("asOf","2026-07-01"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.totalAmount").value("9.08"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(route).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(new com.finemp.security.UserAccountPrincipal(actor))).param("direction","EXPENSE"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isBadRequest());
    }
    @Test void ignoreIsIdempotentAuditedScopedAndCannotBypassClosedPeriod()throws Exception{
        var statement=save(owner,bank,value("-1","Synthetic ignore","ignore"));var command=UUID.randomUUID();var result=ignores.ignore(actor.getId(),owner.getId(),command,statement.getId(),0L);
        assertThat(ignores.ignore(actor.getId(),owner.getId(),command,statement.getId(),0L)).isEqualTo(result);assertThat(statements.findById(statement.getId()).orElseThrow().getStatus()).isEqualTo(StatementStatus.IGNORED);
        assertThatThrownBy(()->ignores.ignore(actor.getId(),owner.getId(),command,statement.getId(),1L)).isInstanceOf(StatementActionConflictException.class);
        assertThatThrownBy(()->ignores.ignore(actor.getId(),other.getId(),UUID.randomUUID(),statement.getId(),0L)).isInstanceOf(OrganizationAccessDeniedException.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM access_audit_events WHERE company_id=? AND action='FINANCIAL_STATEMENT_IGNORED'",Long.class,owner.getId())).isEqualTo(1);
        var pending=save(owner,bank,value("-2","Synthetic closed","closed"));jdbc.update("INSERT INTO financial_periods(id,company_id,period,closed,version,updated_by,updated_at) VALUES(?,?,'2026-07',true,0,?,now())",UUID.randomUUID(),owner.getId(),actor.getId());
        assertThatThrownBy(()->ignores.ignore(actor.getId(),owner.getId(),UUID.randomUUID(),pending.getId(),0L)).isInstanceOf(com.finemp.finance.period.FinancialPeriodClosedException.class);
        assertThat(ignores.ignore(actor.getId(),owner.getId(),command,statement.getId(),0L)).isEqualTo(result);assertThat(statements.findById(pending.getId()).orElseThrow().getStatus()).isEqualTo(StatementStatus.PENDING);
    }
    @Test void ignoreReversalReturnsToPendingIdempotentlyWithAuditAndTheSameGuards()throws Exception{
        var statement=save(owner,bank,value("-1","Synthetic reversal","reversal"));
        var ignored=ignores.ignore(actor.getId(),owner.getId(),UUID.randomUUID(),statement.getId(),0L);
        var command=UUID.randomUUID();
        var result=ignores.reverse(actor.getId(),owner.getId(),command,statement.getId(),ignored.version());
        assertThat(result.version()).isEqualTo(ignored.version()+1);
        assertThat(statements.findById(statement.getId()).orElseThrow().getStatus()).isEqualTo(StatementStatus.PENDING);
        // Mesma chave e mesmo corpo: mesmo recibo; corpo diferente: conflito de idempotência.
        assertThat(ignores.reverse(actor.getId(),owner.getId(),command,statement.getId(),ignored.version())).isEqualTo(result);
        assertThatThrownBy(()->ignores.reverse(actor.getId(),owner.getId(),command,statement.getId(),0L)).isInstanceOf(StatementActionConflictException.class);
        // Já pendente: estado inválido; versão desatualizada: conflito.
        assertThatThrownBy(()->ignores.reverse(actor.getId(),owner.getId(),UUID.randomUUID(),statement.getId(),result.version())).isInstanceOf(StatementActionConflictException.class);
        var again=ignores.ignore(actor.getId(),owner.getId(),UUID.randomUUID(),statement.getId(),result.version());
        assertThatThrownBy(()->ignores.reverse(actor.getId(),owner.getId(),UUID.randomUUID(),statement.getId(),result.version())).isInstanceOf(StatementActionConflictException.class);
        // Conciliado nunca volta por este comando.
        var linked=save(owner,bank,value("-3","Synthetic linked reversal","linked-reversal"));jdbc.update("UPDATE financial_bank_statement_items SET status='RECONCILED',linked_entry_id=? WHERE id=?",entry.getId(),linked.getId());
        assertThatThrownBy(()->ignores.reverse(actor.getId(),owner.getId(),UUID.randomUUID(),linked.getId(),0L)).isInstanceOf(StatementActionConflictException.class);
        assertThatThrownBy(()->ignores.reverse(actor.getId(),other.getId(),UUID.randomUUID(),statement.getId(),again.version())).isInstanceOf(OrganizationAccessDeniedException.class);
        var foreign=save(other,foreignBank,value("-1","Synthetic foreign reversal","foreign-reversal"));
        assertThatThrownBy(()->ignores.reverse(actor.getId(),owner.getId(),UUID.randomUUID(),foreign.getId(),0L)).isInstanceOf(SaasResourceNotFoundException.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM access_audit_events WHERE company_id=? AND action='FINANCIAL_STATEMENT_IGNORE_REVERSED'",Long.class,owner.getId())).isEqualTo(1);
        // Período fechado também bloqueia a reversão.
        jdbc.update("INSERT INTO financial_periods(id,company_id,period,closed,version,updated_by,updated_at) VALUES(?,?,'2026-07',true,0,?,now())",UUID.randomUUID(),owner.getId(),actor.getId());
        assertThatThrownBy(()->ignores.reverse(actor.getId(),owner.getId(),UUID.randomUUID(),statement.getId(),again.version())).isInstanceOf(com.finemp.finance.period.FinancialPeriodClosedException.class);
        jdbc.update("DELETE FROM financial_periods WHERE company_id=?",owner.getId());
        var route="/api/companies/"+owner.getId()+"/statement-items/"+statement.getId()+"/ignore-reversals";
        var principal=org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(new com.finemp.security.UserAccountPrincipal(actor));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(route).with(principal).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf())
                .header("Idempotency-Key",UUID.randomUUID().toString()).contentType(org.springframework.http.MediaType.APPLICATION_JSON).content("{\"expectedVersion\":"+again.version()+"}"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.version").value(again.version()+1));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(route).with(principal).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf())
                .header("Idempotency-Key",UUID.randomUUID().toString()).contentType(org.springframework.http.MediaType.APPLICATION_JSON).content("{\"expectedVersion\":"+(again.version()+1)+"}"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isConflict())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.code").value("INVALID_STATE"));
    }
    @Test void ignoreRejectsAlreadyReconciledAndForeignItems(){
        var statement=save(owner,bank,value("-1","Synthetic linked","linked-ignore"));jdbc.update("UPDATE financial_bank_statement_items SET status='RECONCILED',linked_entry_id=? WHERE id=?",entry.getId(),statement.getId());
        assertThatThrownBy(()->ignores.ignore(actor.getId(),owner.getId(),UUID.randomUUID(),statement.getId(),0L)).isInstanceOf(StatementActionConflictException.class);
        var foreign=save(other,foreignBank,value("-1","Synthetic foreign","foreign-ignore"));assertThatThrownBy(()->ignores.ignore(actor.getId(),owner.getId(),UUID.randomUUID(),foreign.getId(),0L)).isInstanceOf(SaasResourceNotFoundException.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM financial_statement_action_receipts WHERE company_id=?",Long.class,owner.getId())).isZero();
    }
    @Test void ignoreRollsBackWithOuterTransactionAndConcurrentRetriesReturnOneResult()throws Exception{
        var statement=save(owner,bank,value("-1","Synthetic ignore","ignore"));var command=UUID.randomUUID();
        assertThatThrownBy(()->new TransactionTemplate(transactions).execute(status->{ignores.ignore(actor.getId(),owner.getId(),command,statement.getId(),0L);throw new IllegalStateException("synthetic rollback");})).isInstanceOf(IllegalStateException.class);
        assertThat(statements.findById(statement.getId()).orElseThrow().getStatus()).isEqualTo(StatementStatus.PENDING);
        var pool=Executors.newFixedThreadPool(2);var start=new CountDownLatch(1);
        try{Callable<StatementIgnoreCommandService.Receipt> task=()->{if(!start.await(5,TimeUnit.SECONDS))throw new IllegalStateException("Barrier");return ignores.ignore(actor.getId(),owner.getId(),command,statement.getId(),0L);};var a=pool.submit(task);var b=pool.submit(task);start.countDown();assertThat(a.get(15,TimeUnit.SECONDS)).isEqualTo(b.get(15,TimeUnit.SECONDS));}finally{start.countDown();pool.shutdownNow();}
        assertThat(jdbc.queryForObject("SELECT count(*) FROM financial_statement_action_receipts WHERE company_id=?",Long.class,owner.getId())).isEqualTo(1);
    }
    @Test void ignoreHttpRequiresCsrfAndStrictBody()throws Exception{
        var statement=save(owner,bank,value("-1","Synthetic http","http"));var route="/api/companies/"+owner.getId()+"/statement-items/"+statement.getId()+"/ignore";
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(route).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(new com.finemp.security.UserAccountPrincipal(actor))).header("Idempotency-Key",UUID.randomUUID()).contentType("application/json").content("{\"expectedVersion\":0}"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isForbidden());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(route).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(new com.finemp.security.UserAccountPrincipal(actor))).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf()).header("Idempotency-Key",UUID.randomUUID()).contentType("application/json").content("{\"expectedVersion\":0,\"extra\":1}"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isBadRequest());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(route).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(new com.finemp.security.UserAccountPrincipal(actor))).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf()).header("Idempotency-Key",UUID.randomUUID()).contentType("application/json").content("{\"expectedVersion\":0}"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.version").value(1));
    }
    @Test void reconciliationHttpRoutesAreAuthorizedAndProtectedByCsrf()throws Exception{
        var statement=save(owner,bank,value("-1.00","Synthetic reconcile http","reconcile-http"));
        var reconcileRoute="/api/companies/"+owner.getId()+"/statement-items/"+statement.getId()+"/reconcile";
        var reconcileBody="{\"expectedStatementVersion\":0,\"entryId\":\""+entry.getId()+"\",\"expectedEntryVersion\":0}";
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(reconcileRoute)
                .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(new com.finemp.security.UserAccountPrincipal(actor)))
                .header("Idempotency-Key",UUID.randomUUID()).contentType("application/json").content(reconcileBody))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isForbidden());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(reconcileRoute)
                .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(new com.finemp.security.UserAccountPrincipal(actor)))
                .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf())
                .header("Idempotency-Key",UUID.randomUUID()).contentType("application/json").content(reconcileBody))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.itemVersion").value(1));

        var createStatement=save(owner,bank,value("-2.50","Synthetic create http","create-http"));
        var createRoute="/api/companies/"+owner.getId()+"/statement-items/"+createStatement.getId()+"/create-entry";
        var category=categoryIds.get(owner.getId());
        var createBody="{\"expectedStatementVersion\":0,\"values\":{\"description\":\"Synthetic create http\",\"documentDate\":\"2026-07-01\",\"entryDate\":\"2026-07-01\",\"competence\":\"2026-07\",\"dueDate\":\"2026-07-01\",\"categoryId\":\""+category+"\",\"partnerId\":null,\"resultCenterId\":null,\"costBehaviorOverride\":null,\"paymentMethod\":\"Pix\",\"documentNumber\":\"\",\"notes\":\"\"}}";
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(createRoute)
                .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(new com.finemp.security.UserAccountPrincipal(actor)))
                .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf())
                .header("Idempotency-Key",UUID.randomUUID()).contentType("application/json").content(createBody))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.itemVersion").value(1));
    }

    @Test void monthlyCashTotalsUsePaymentDateAndEffectiveValueOrOpenDueDate()throws Exception{
        var paid=entry(owner,bank);jdbc.update("UPDATE financial_entries SET nominal_amount=100,payment_date=DATE '2026-08-05',actual_paid_amount=75.30 WHERE id=?",paid.getId());
        var group=categories.saveAndFlush(FinancialCategory.group(owner,FinancialDirection.INCOME,1,"Synthetic Income Group"));var sub=categories.saveAndFlush(FinancialCategory.subcategory(group,1,"Synthetic Income Category"));
        var d=LocalDate.of(2026,7,1);entries.saveAndFlush(new FinancialEntry(owner,new FinancialEntryValues(FinancialDirection.INCOME,"Synthetic monthly income",new BigDecimal("10.10"),d,d,YearMonth.of(2026,7),d,null,null,bank.getId(),sub.getId(),null,null,null,"","",""),actor.getId()));
        var result=monthly.report(actor.getId(),owner.getId(),2026);assertThat(result.months()).hasSize(12);
        assertThat(result.months().get(6).openIncome()).isEqualByComparingTo("10.10");assertThat(result.months().get(6).openExpense()).isEqualByComparingTo("1.00");
        assertThat(result.months().get(7).realExpense()).isEqualByComparingTo("75.30");assertThat(result.months().get(0).realIncome()).isEqualByComparingTo("0.00");
        assertThat(monthly.report(actor.getId(),owner.getId(),9999).months()).hasSize(12);
        assertThatThrownBy(()->monthly.report(actor.getId(),other.getId(),2026)).isInstanceOf(OrganizationAccessDeniedException.class);
        var route="/api/companies/"+owner.getId()+"/financial-reports/monthly-cash-totals";
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(route).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(new com.finemp.security.UserAccountPrincipal(actor))).param("year","2026"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.months[7].realExpense").value("75.30"));
    }
    @Test void monthlyCashTotalsKeepExactSumsBeyondIndividualMoneyPrecision(){
        var otherEntry=entry(owner,bank);jdbc.update("UPDATE financial_entries SET nominal_amount=99999999999999999.99 WHERE id IN (?,?)",entry.getId(),otherEntry.getId());
        var july=monthly.report(actor.getId(),owner.getId(),2026).months().get(6);assertThat(july.openExpense()).isEqualByComparingTo("199999999999999999.98");
    }
    @Test void dailyCashTotalsUseRealPaymentAndOpenDueDatesIncludingLeapDay()throws Exception{
        var paid=entry(owner,bank);var open=entry(owner,bank);jdbc.update("UPDATE financial_entries SET payment_date=DATE '2024-02-01',actual_paid_amount=1.23 WHERE id=?",paid.getId());jdbc.update("UPDATE financial_entries SET due_date=DATE '2024-02-29' WHERE id=?",open.getId());
        var result=daily.report(actor.getId(),owner.getId(),"2024-02");assertThat(result.days()).hasSize(29);assertThat(result.days().getFirst().realExpense()).isEqualByComparingTo("1.23");assertThat(result.days().getLast().openExpense()).isEqualByComparingTo("1.00");
        assertThat(daily.report(actor.getId(),owner.getId(),"9999-12").days()).hasSize(31);
        assertThatThrownBy(()->daily.report(actor.getId(),other.getId(),"2024-02")).isInstanceOf(OrganizationAccessDeniedException.class);
        var route="/api/companies/"+owner.getId()+"/financial-reports/daily-cash-totals";
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(route).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(new com.finemp.security.UserAccountPrincipal(actor))).param("month","2024-02"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.days[0].realExpense").value("1.23"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(route).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(new com.finemp.security.UserAccountPrincipal(actor))).param("month","2024-13"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isBadRequest());
    }
    @Test void statementItemReadFiltersAndPaginatesWithinCompanyAndAccount()throws Exception{
        var a=save(owner,bank,value("-1.20","Synthetic first","r1"));var b=save(owner,bank,value("2.50","Synthetic ignored","r2"));save(other,foreignBank,value("9","Synthetic foreign","foreign-r"));
        jdbc.update("UPDATE financial_bank_statement_items SET status='IGNORED',posted_date=DATE '2026-08-01' WHERE id=?",b.getId());
        var all=statementReads.list(actor.getId(),owner.getId(),bank.getId(),null,null,null,0,1);assertThat(all.totalItems()).isEqualTo(2);assertThat(all.items().getFirst().id()).isEqualTo(b.getId());
        var pending=statementReads.list(actor.getId(),owner.getId(),bank.getId(),StatementStatus.PENDING,LocalDate.of(2026,7,1),LocalDate.of(2026,7,31),0,20);assertThat(pending.totalItems()).isEqualTo(1);assertThat(pending.items().getFirst().id()).isEqualTo(a.getId());assertThat(pending.items().getFirst().values().signedAmount()).isEqualByComparingTo("-1.20");
        assertThatThrownBy(()->statementReads.list(actor.getId(),other.getId(),foreignBank.getId(),null,null,null,0,20)).isInstanceOf(OrganizationAccessDeniedException.class);
        assertThatThrownBy(()->statementReads.list(actor.getId(),owner.getId(),foreignBank.getId(),null,null,null,0,20)).isInstanceOf(SaasResourceNotFoundException.class);
        var route="/api/companies/"+owner.getId()+"/bank-accounts/"+bank.getId()+"/statement-items";
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(route).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(new com.finemp.security.UserAccountPrincipal(actor))).param("status","PENDING"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items[0].values.signedAmount").value("-1.20"));
    }
    @Test void openTitlesDetailMatchesAgingWithAsOfCompetenceAndPagination()throws Exception{
        LocalDate base=LocalDate.of(2026,7,1);var late=entry(owner,bank);var future=entry(owner,bank);var settled=entry(owner,bank);
        jdbc.update("UPDATE financial_entries SET due_date=?,payment_date=? WHERE id=?",base.minusDays(31),base.plusDays(1),late.getId());
        jdbc.update("UPDATE financial_entries SET due_date=?,competence='2026-08' WHERE id=?",base.plusDays(31),future.getId());jdbc.update("UPDATE financial_entries SET payment_date=? WHERE id=?",base,settled.getId());
        var first=openTitles.list(actor.getId(),owner.getId(),FinancialDirection.EXPENSE,base,com.finemp.finance.reporting.OpenTitlesAgingService.Scope.ALL,0,1);
        assertThat(first.totalItems()).isEqualTo(3);assertThat(first.items().getFirst().id()).isEqualTo(late.getId());assertThat(first.items().getFirst().daysLate()).isEqualTo(31);assertThat(first.items().getFirst().band()).isEqualTo(com.finemp.finance.reporting.OpenTitlesAgingService.Band.OVERDUE_31_60);
        var second=openTitles.list(actor.getId(),owner.getId(),FinancialDirection.EXPENSE,base,com.finemp.finance.reporting.OpenTitlesAgingService.Scope.ALL,1,1);assertThat(second.items().getFirst().band()).isEqualTo(com.finemp.finance.reporting.OpenTitlesAgingService.Band.DUE_0_30);
        assertThat(openTitles.list(actor.getId(),owner.getId(),FinancialDirection.EXPENSE,base,com.finemp.finance.reporting.OpenTitlesAgingService.Scope.COMPETENCE,0,20).totalItems()).isEqualTo(2);
        assertThat(first.totalItems()).isEqualTo(aging.report(actor.getId(),owner.getId(),FinancialDirection.EXPENSE,base,com.finemp.finance.reporting.OpenTitlesAgingService.Scope.ALL).totalCount());
        assertThatThrownBy(()->openTitles.list(actor.getId(),other.getId(),FinancialDirection.EXPENSE,base,com.finemp.finance.reporting.OpenTitlesAgingService.Scope.ALL,0,10)).isInstanceOf(OrganizationAccessDeniedException.class);
        var route="/api/companies/"+owner.getId()+"/financial-reports/open-titles";
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(route).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(new com.finemp.security.UserAccountPrincipal(actor))).param("direction","EXPENSE").param("asOf","2026-07-01").param("size","1"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items[0].nominalAmount").value("1.00"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(route).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(new com.finemp.security.UserAccountPrincipal(actor))).param("direction","EXPENSE").param("asOf","2026-07-01").param("band","DUE_31_60").param("size","1"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.totalItems").value(1)).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items[0].id").value(future.getId().toString()));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(route).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(new com.finemp.security.UserAccountPrincipal(actor))).param("direction","EXPENSE").param("asOf","2026-07-01").param("band","UNKNOWN"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isBadRequest());
    }
    @Test void closedLinkedStatementMustBlockUpdateReversalAndDeletionAtomically(){
        LocalDate august=LocalDate.of(2026,8,1);
        jdbc.update("UPDATE financial_entries SET competence='2026-08',payment_date=? WHERE id=?",august,entry.getId());
        var linked=save(owner,bank,value("-1","Closed linked statement","CLOSED-LINK"));
        jdbc.update("UPDATE financial_bank_statement_items SET status='RECONCILED',linked_entry_id=? WHERE id=?",entry.getId(),linked.getId());
        jdbc.update("INSERT INTO financial_periods(id,company_id,period,closed,version,updated_by,updated_at) VALUES(?,?,'2026-07',true,0,?,now())",UUID.randomUUID(),owner.getId(),actor.getId());
        var update=new FinancialEntryCommandData(FinancialDirection.EXPENSE,"Changed",BigDecimal.ONE,august,august,YearMonth.of(2026,8),august,august,bank.getId(),categoryIds.get(owner.getId()),null,null,null,"","","");
        assertThatThrownBy(()->entryCommands.update(actor.getId(),owner.getId(),UUID.randomUUID(),entry.getId(),0L,update)).isInstanceOf(com.finemp.finance.period.FinancialPeriodClosedException.class);
        assertThatThrownBy(()->settlements.reverse(actor.getId(),owner.getId(),UUID.randomUUID(),entry.getId(),0L)).isInstanceOf(com.finemp.finance.period.FinancialPeriodClosedException.class);
        assertThatThrownBy(()->deletions.delete(actor.getId(),owner.getId(),UUID.randomUUID(),entry.getId(),0L)).isInstanceOf(com.finemp.finance.period.FinancialPeriodClosedException.class);
        var unchanged=entries.findById(entry.getId()).orElseThrow();assertThat(unchanged.getVersion()).isZero();assertThat(unchanged.getValues().paymentDate()).isEqualTo(august);assertThat(unchanged.getValues().description()).isEqualTo("Synthetic statement entry");
        assertThat(statements.findById(linked.getId()).orElseThrow().getLinkedEntryId()).isEqualTo(entry.getId());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM financial_entry_command_receipts WHERE company_id=?",Long.class,owner.getId())).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM financial_entry_events WHERE company_id=?",Long.class,owner.getId())).isZero();
    }
    @Test void linkedPeriodLookupMustIgnoreOtherCompaniesAndUnlinkedEntries(){
        var linked=save(other,foreignBank,value("-1","Foreign closed statement","FOREIGN-CLOSED"));
        jdbc.update("UPDATE financial_bank_statement_items SET status='RECONCILED',linked_entry_id=? WHERE id=?",foreignEntry.getId(),linked.getId());
        jdbc.update("INSERT INTO financial_periods(id,company_id,period,closed,version,updated_by,updated_at) VALUES(?,?,'2026-07',true,0,?,now())",UUID.randomUUID(),other.getId(),actor.getId());
        var tx=new TransactionTemplate(transactions);
        tx.executeWithoutResult(status->{companies.findLockedById(owner.getId());entryGuard.requireLinkedStatementPeriodsOpen(owner.getId(),List.of(entry.getId(),foreignEntry.getId()));});
        assertThatThrownBy(()->tx.executeWithoutResult(status->{companies.findLockedById(other.getId());entryGuard.requireLinkedStatementPeriodsOpen(other.getId(),List.of(foreignEntry.getId()));})).isInstanceOf(com.finemp.finance.period.FinancialPeriodClosedException.class);
    }
    @Test void demonstrablePresentationCoreReconcilesDreCashTitlesAndEffects()throws Exception{
        var group=categories.saveAndFlush(FinancialCategory.group(owner,FinancialDirection.INCOME,1,"Synthetic demonstration"));
        var category=categories.saveAndFlush(FinancialCategory.subcategory(group,1,"Synthetic revenue"));
        jdbc.update("UPDATE financial_categories SET dre_line='REC' WHERE id=?",category.getId());
        var july=LocalDate.of(2026,7,1);
        for(int position=0;position<3;position++){
            var nominal=new BigDecimal(position==2?"1.00":"3.00");
            var due=position==2?LocalDate.of(2026,8,10):july;
            entries.saveAndFlush(new FinancialEntry(owner,new FinancialEntryValues(FinancialDirection.INCOME,"Synthetic demo "+position,nominal,july,july,YearMonth.of(2026,7),due,position==0?july:null,position==0?new BigDecimal("3.10"):null,bank.getId(),category.getId(),null,null,null,"","",""),actor.getId()));
        }
        var snapshot=presentation.snapshot(actor.getId(),owner.getId(),"2026-07",LocalDate.of(2026,7,31),com.finemp.finance.reporting.OpenTitlesAgingService.Scope.ALL);
        assertThat(snapshot.operationalDre().subtotals().netRevenue()).isEqualByComparingTo("7.00");
        assertThat(snapshot.operationalDre().subtotals().netResult()).isEqualByComparingTo("6.10");
        assertThat(snapshot.cashYear().months().get(6).realIncome()).isEqualByComparingTo("3.10");
        assertThat(snapshot.cashYear().months().get(6).openIncome()).isEqualByComparingTo("3.00");
        assertThat(snapshot.cashYear().months().get(7).openIncome()).isEqualByComparingTo("1.00");
        assertThat(snapshot.receivables().totalAmount()).isEqualByComparingTo("4.00");
        assertThat(snapshot.receivables().overdueAmount()).isEqualByComparingTo("3.00");
        assertThat(snapshot.payables().totalAmount()).isEqualByComparingTo("1.00");
        assertThat(snapshot.indicators().dre().netMargin().percent()).isEqualTo(new BigDecimal("87.1"));
        assertThat(snapshot.indicators().receivables().overdueRate().percent()).isEqualTo(new BigDecimal("75.0"));
        for(var line:snapshot.operationalDre().lines()){
            var trace=dreEffects.list(actor.getId(),owner.getId(),"2026-07",line.line(),0,100);
            assertThat(trace.items().stream().map(com.finemp.finance.reporting.OperationalDreEffectReadService.View::amount).reduce(BigDecimal.ZERO,BigDecimal::add)).isEqualByComparingTo(line.amount());
        }
        var principal=org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(new com.finemp.security.UserAccountPrincipal(actor));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/companies/"+owner.getId()+"/financial-reports/presentation-snapshot").with(principal).param("month","2026-07").param("asOf","2026-07-31").param("scope","ALL"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.operationalDre.subtotals.netResult").value("6.10"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.indicators.receivables.overdueRate.percent").value("75.0"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/companies/"+owner.getId()+"/financial-reports/operational-dre/effects").with(principal).param("month","2026-07").param("line","RFIN"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.totalItems").value(1))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items[0].amount").value("0.10"));
    }
    @Test void presentationIndicatorsUsePersistedAmountsAndSelectedMonth()throws Exception{
        var incomeGroup=categories.saveAndFlush(FinancialCategory.group(owner,FinancialDirection.INCOME,1,"Synthetic indicator income"));
        var incomeCategory=categories.saveAndFlush(FinancialCategory.subcategory(incomeGroup,1,"Synthetic revenue"));
        jdbc.update("UPDATE financial_categories SET dre_line='REC' WHERE id=?",incomeCategory.getId());
        var date=LocalDate.of(2026,7,1);
        entries.saveAndFlush(new FinancialEntry(owner,new FinancialEntryValues(FinancialDirection.INCOME,"Synthetic indicator receipt",new BigDecimal("3.00"),date,date,YearMonth.of(2026,7),date,date,new BigDecimal("3.00"),bank.getId(),incomeCategory.getId(),null,null,null,"","",""),actor.getId()));
        jdbc.update("UPDATE financial_entries SET payment_date=DATE '2026-07-02' WHERE id=?",entry.getId());
        var july=presentation.snapshot(actor.getId(),owner.getId(),"2026-07",LocalDate.of(2026,7,31),com.finemp.finance.reporting.OpenTitlesAgingService.Scope.ALL);
        assertThat(july.indicators().cash().generation()).isEqualByComparingTo("2.00");
        assertThat(july.indicators().cash().margin().percent()).isEqualTo(new BigDecimal("66.7"));
        assertThat(july.indicators().dre().netMargin().percent()).isEqualTo(new BigDecimal("66.7"));
        assertThat(presentation.snapshot(actor.getId(),owner.getId(),"2026-08",LocalDate.of(2026,7,31),com.finemp.finance.reporting.OpenTitlesAgingService.Scope.ALL).indicators().cash().generation()).isEqualByComparingTo("0.00");
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/companies/"+owner.getId()+"/financial-reports/presentation-snapshot").with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(new com.finemp.security.UserAccountPrincipal(actor))).param("month","2026-07").param("asOf","2026-07-31").param("scope","ALL"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.indicators.cash.margin.percent").value("66.7"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.indicators.dre.netMargin.availability").value("AVAILABLE"));
    }
    @Test void presentationKeepsOneSnapshotWhenPaymentCommitsBetweenBlocks(){
        org.mockito.Mockito.doAnswer(call->{
            Object firstBlock=call.callRealMethod();
            var concurrent=new TransactionTemplate(transactions);concurrent.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            concurrent.executeWithoutResult(status->jdbc.update("UPDATE financial_entries SET payment_date=DATE '2026-07-02',actual_paid_amount=2.00 WHERE id=?",entry.getId()));
            return firstBlock;
        }).when(dailySnapshotProbe).report(actor.getId(),owner.getId(),"2026-07");
        var snapshot=presentation.snapshot(actor.getId(),owner.getId(),"2026-07",LocalDate.of(2026,7,31),com.finemp.finance.reporting.OpenTitlesAgingService.Scope.ALL);
        assertThat(snapshot.partial()).isTrue();assertThat(snapshot.schemaVersion()).isEqualTo(1);assertThat(snapshot.companyId()).isEqualTo(owner.getId());
        assertThat(snapshot.cashMonth().days().getFirst().openExpense()).isEqualByComparingTo("1.00");
        assertThat(snapshot.cashYear().totalOpenExpense()).isEqualByComparingTo("1.00");assertThat(snapshot.cashYear().totalRealExpense()).isEqualByComparingTo("0.00");
        assertThat(snapshot.payables().totalAmount()).isEqualByComparingTo("1.00");assertThat(snapshot.receivables().totalAmount()).isEqualByComparingTo("0.00");
        assertThat(snapshot.operationalDre()).isNotNull();assertThat(snapshot.operationalDre().partial()).isTrue();assertThat(snapshot.operationalDre().month()).isEqualTo("2026-07");
        assertThat(dreLine(snapshot.operationalDre(),OperationalDreLine.DADM).amount()).isEqualByComparingTo("-1.00");
        assertThat(dreLine(snapshot.operationalDre(),OperationalDreLine.DFIN).settlementDifference()).isEqualByComparingTo("0.00");
        assertThat(snapshot.indicators().cash().generation()).isEqualByComparingTo("0.00");
        assertThat(snapshot.indicators().dre().netMargin().numerator()).isEqualByComparingTo("-1.00");
        assertThat(snapshot.indicators().dre().netMargin().percent()).isNull();
        assertThat(snapshot.indicators().receivables().overdueRate().percent()).isNull();
        assertThat(jdbc.queryForObject("SELECT actual_paid_amount FROM financial_entries WHERE id=?",BigDecimal.class,entry.getId())).isEqualByComparingTo("2.00");
        assertThat(aging.report(actor.getId(),owner.getId(),FinancialDirection.EXPENSE,LocalDate.of(2026,7,31),com.finemp.finance.reporting.OpenTitlesAgingService.Scope.ALL).totalCount()).isZero();
        assertThat(dreLine(operationalDre.report(actor.getId(),owner.getId(),"2026-07"),OperationalDreLine.DFIN).settlementDifference()).isEqualByComparingTo("-1.00");
    }
    @Test void monthlyActivityBreakdownUsesCurrentInheritanceAndPreservesExactTotals()throws Exception{
        UUID inherited=categoryIds.get(owner.getId());var parent=categories.findById(categories.findById(inherited).orElseThrow().getParentId()).orElseThrow();
        jdbc.update("UPDATE financial_categories SET cash_activity='FINANCING' WHERE id=?",parent.getId());
        var override=categories.saveAndFlush(FinancialCategory.subcategory(parent,2,"Synthetic investment"));
        jdbc.update("UPDATE financial_categories SET cash_activity='INVESTING' WHERE id=?",override.getId());
        var paid=entry(owner,bank);jdbc.update("UPDATE financial_entries SET category_id=?,nominal_amount=2.34,payment_date=DATE '2026-08-05',actual_paid_amount=2.30 WHERE id=?",override.getId(),paid.getId());
        var incomeGroup=categories.saveAndFlush(FinancialCategory.group(owner,FinancialDirection.INCOME,1,"Synthetic operating income"));
        var incomeCategory=categories.saveAndFlush(FinancialCategory.subcategory(incomeGroup,1,"Synthetic income"));var date=LocalDate.of(2026,7,1);
        entries.saveAndFlush(new FinancialEntry(owner,new FinancialEntryValues(FinancialDirection.INCOME,"Synthetic activity income",new BigDecimal("0.10"),date,date,YearMonth.of(2026,7),date,null,null,bank.getId(),incomeCategory.getId(),null,null,null,"","",""),actor.getId()));
        var result=monthly.report(actor.getId(),owner.getId(),2026);assertThat(result.activityMonths()).hasSize(36);
        assertThat(result.activityMonths().stream().filter(a->a.month()==7 && a.activity()==CashActivity.FINANCING).findFirst().orElseThrow().openExpense()).isEqualByComparingTo("1.00");
        assertThat(result.activityMonths().stream().filter(a->a.month()==8 && a.activity()==CashActivity.INVESTING).findFirst().orElseThrow().realExpense()).isEqualByComparingTo("2.30");
        assertThat(result.activityMonths().stream().filter(a->a.month()==7 && a.activity()==CashActivity.OPERATING).findFirst().orElseThrow().openIncome()).isEqualByComparingTo("0.10");
        for(var month:result.months()){
            var slices=result.activityMonths().stream().filter(a->a.month()==month.month()).toList();assertThat(slices).hasSize(3);
            assertThat(slices.stream().map(com.finemp.finance.reporting.MonthlyCashTotalsService.ActivityMonth::realIncome).reduce(BigDecimal.ZERO,BigDecimal::add)).isEqualByComparingTo(month.realIncome());
            assertThat(slices.stream().map(com.finemp.finance.reporting.MonthlyCashTotalsService.ActivityMonth::realExpense).reduce(BigDecimal.ZERO,BigDecimal::add)).isEqualByComparingTo(month.realExpense());
            assertThat(slices.stream().map(com.finemp.finance.reporting.MonthlyCashTotalsService.ActivityMonth::openIncome).reduce(BigDecimal.ZERO,BigDecimal::add)).isEqualByComparingTo(month.openIncome());
            assertThat(slices.stream().map(com.finemp.finance.reporting.MonthlyCashTotalsService.ActivityMonth::openExpense).reduce(BigDecimal.ZERO,BigDecimal::add)).isEqualByComparingTo(month.openExpense());
        }
        assertThat(result.totalRealExpense()).isEqualByComparingTo("2.30");assertThat(result.totalOpenExpense()).isEqualByComparingTo("1.00");
        assertThat(monthly.report(actor.getId(),owner.getId(),9999).activityMonths()).allSatisfy(a->{assertThat(a.realExpense()).isEqualByComparingTo("0.00");assertThat(a.openExpense()).isEqualByComparingTo("0.00");});
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/companies/"+owner.getId()+"/financial-reports/monthly-cash-totals").with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(new com.finemp.security.UserAccountPrincipal(actor))).param("year","2026"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.activityMonths.length()").value(36)).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.activityMonths[22].realExpense").value("2.30"));
    }
    @Test void cashTitleDetailMatchesMonthlyAmountsAndFiltersBeforePagination()throws Exception{
        var realized=com.finemp.finance.reporting.CashTitlesReadService.State.REALIZED;var open=com.finemp.finance.reporting.CashTitlesReadService.State.OPEN;
        var category=categories.findById(categoryIds.get(owner.getId())).orElseThrow();
        jdbc.update("UPDATE financial_categories SET cash_activity='FINANCING' WHERE id=?",category.getParentId());
        var override=categories.saveAndFlush(FinancialCategory.subcategory(categories.findById(category.getParentId()).orElseThrow(),2,"Synthetic investment"));
        jdbc.update("UPDATE financial_categories SET cash_activity='INVESTING' WHERE id=?",override.getId());
        var first=entry(owner,bank);var next=entry(owner,bank);var fallback=entry(owner,bank);
        jdbc.update("UPDATE financial_entries SET category_id=?,nominal_amount=2.34,payment_date=DATE '2026-08-05',actual_paid_amount=2.30 WHERE id=?",override.getId(),first.getId());
        jdbc.update("UPDATE financial_entries SET category_id=?,nominal_amount=0.10,payment_date=DATE '2026-08-06',actual_paid_amount=0.10 WHERE id=?",override.getId(),next.getId());
        jdbc.update("UPDATE financial_entries SET nominal_amount=0.20,payment_date=DATE '2026-08-07' WHERE id=?",fallback.getId());
        jdbc.update("UPDATE financial_entries SET payment_date=DATE '2026-08-05',actual_paid_amount=999.99 WHERE id=?",foreignEntry.getId());
        var a=cashTitles.list(actor.getId(),owner.getId(),"2026-08",FinancialDirection.EXPENSE,realized,CashActivity.INVESTING,0,1);
        var b=cashTitles.list(actor.getId(),owner.getId(),"2026-08",FinancialDirection.EXPENSE,realized,CashActivity.INVESTING,1,1);
        assertThat(a.totalItems()).isEqualTo(2);assertThat(a.totalPages()).isEqualTo(2);assertThat(a.items().getFirst().id()).isEqualTo(first.getId());assertThat(b.items().getFirst().id()).isEqualTo(next.getId());
        assertThat(a.items().getFirst().nominalAmount()).isEqualByComparingTo("2.34");assertThat(a.items().getFirst().amount()).isEqualByComparingTo("2.30");assertThat(a.items().getFirst().cashDate()).isEqualTo(LocalDate.of(2026,8,5));
        var subtotal=monthly.report(actor.getId(),owner.getId(),2026).activityMonths().stream().filter(m->m.month()==8 && m.activity()==CashActivity.INVESTING).findFirst().orElseThrow();
        assertThat(a.items().getFirst().amount().add(b.items().getFirst().amount())).isEqualByComparingTo(subtotal.realExpense());
        assertThat(cashTitles.list(actor.getId(),owner.getId(),"2026-08",FinancialDirection.EXPENSE,realized,null,0,100).items().stream().map(com.finemp.finance.reporting.CashTitlesReadService.View::amount).reduce(BigDecimal.ZERO,BigDecimal::add)).isEqualByComparingTo("2.60");
        var unpaid=cashTitles.list(actor.getId(),owner.getId(),"2026-07",FinancialDirection.EXPENSE,open,CashActivity.FINANCING,0,20);
        assertThat(unpaid.totalItems()).isEqualTo(1);assertThat(unpaid.items().getFirst().id()).isEqualTo(entry.getId());assertThat(unpaid.items().getFirst().amount()).isEqualByComparingTo("1.00");
        assertThat(cashTitles.list(actor.getId(),owner.getId(),"2026-07",FinancialDirection.EXPENSE,realized,null,0,20).totalItems()).isZero();
        assertThat(cashTitles.list(actor.getId(),owner.getId(),"2026-08",FinancialDirection.INCOME,realized,null,0,20).totalItems()).isZero();
        assertThat(cashTitles.list(actor.getId(),owner.getId(),"9999-12",FinancialDirection.EXPENSE,open,null,0,20).totalItems()).isZero();
        var route="/api/companies/"+owner.getId()+"/financial-reports/monthly-cash-totals/titles";
        var principal=new com.finemp.security.UserAccountPrincipal(actor);
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(route).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(principal)).param("month","2026-08").param("direction","EXPENSE").param("state","REALIZED").param("activity","INVESTING").param("size","1"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("Cache-Control","no-store"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.totalItems").value(2)).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items[0].amount").value("2.30"));
        for(String invalid:List.of("0000-01","2026-13","2026-1"))mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(route).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(principal)).param("month",invalid).param("direction","EXPENSE").param("state","OPEN")).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isBadRequest());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(route).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(principal)).param("month","2026-07").param("direction","EXPENSE")).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isBadRequest());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(route).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(principal)).param("month","2026-07").param("direction","EXPENSE").param("state","OPEN").param("size","101")).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isBadRequest());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(route.replace(owner.getId().toString(),other.getId().toString())).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(principal)).param("month","2026-07").param("direction","EXPENSE").param("state","OPEN")).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isForbidden());
        jdbc.update("DELETE FROM company_access_grant_permissions WHERE company_access_grant_id IN (SELECT id FROM company_access_grants WHERE user_account_id=?)",actor.getId());
        assertThatThrownBy(()->cashTitles.list(actor.getId(),owner.getId(),"2026-07",FinancialDirection.EXPENSE,open,null,0,20)).isInstanceOf(OrganizationAccessDeniedException.class);
    }
    @Test void cashCategorySubtotalsKeepIdentitiesAndMatchFilteredTitlePages()throws Exception{
        var open=com.finemp.finance.reporting.CashTitlesReadService.State.OPEN;var realized=com.finemp.finance.reporting.CashTitlesReadService.State.REALIZED;
        var original=categories.findById(categoryIds.get(owner.getId())).orElseThrow();var group=categories.findById(original.getParentId()).orElseThrow();
        jdbc.update("UPDATE financial_categories SET cash_activity='FINANCING' WHERE id=?",group.getId());
        var homonym=categories.saveAndFlush(FinancialCategory.subcategory(group,2,original.getName()));
        jdbc.update("UPDATE financial_categories SET cash_activity='INVESTING' WHERE id=?",homonym.getId());
        var a=entry(owner,bank);var b=entry(owner,bank);var paid=entry(owner,bank);
        jdbc.update("UPDATE financial_entries SET category_id=?,nominal_amount=2.34 WHERE id=?",homonym.getId(),a.getId());
        jdbc.update("UPDATE financial_entries SET category_id=?,nominal_amount=0.10 WHERE id=?",homonym.getId(),b.getId());
        jdbc.update("UPDATE financial_entries SET category_id=?,nominal_amount=3.45,payment_date=DATE '2026-08-01',actual_paid_amount=3.40 WHERE id=?",homonym.getId(),paid.getId());
        var totals=cashTitles.byCategory(actor.getId(),owner.getId(),"2026-07",FinancialDirection.EXPENSE,open,null,0,20);
        assertThat(totals.totalItems()).isEqualTo(2);assertThat(totals.items()).extracting(com.finemp.finance.reporting.CashTitlesReadService.CategoryTotal::categoryId).containsExactly(original.getId(),homonym.getId());
        var secondGroup=totals.items().getLast();assertThat(secondGroup.categoryName()).isEqualTo(totals.items().getFirst().categoryName());assertThat(secondGroup.groupId()).isEqualTo(group.getId());assertThat(secondGroup.activity()).isEqualTo(CashActivity.INVESTING);assertThat(secondGroup.titleCount()).isEqualTo(2);assertThat(secondGroup.amount()).isEqualByComparingTo("2.44");
        assertThat(totals.items().stream().map(com.finemp.finance.reporting.CashTitlesReadService.CategoryTotal::amount).reduce(BigDecimal.ZERO,BigDecimal::add)).isEqualByComparingTo(monthly.report(actor.getId(),owner.getId(),2026).months().get(6).openExpense());
        var page=cashTitles.byCategory(actor.getId(),owner.getId(),"2026-07",FinancialDirection.EXPENSE,open,null,1,1);assertThat(page.totalItems()).isEqualTo(2);assertThat(page.totalPages()).isEqualTo(2);assertThat(page.items()).containsExactly(secondGroup);
        var detail=cashTitles.list(actor.getId(),owner.getId(),"2026-07",FinancialDirection.EXPENSE,open,CashActivity.INVESTING,homonym.getId(),0,20);
        assertThat(detail.totalItems()).isEqualTo(secondGroup.titleCount());assertThat(detail.items().stream().map(com.finemp.finance.reporting.CashTitlesReadService.View::amount).reduce(BigDecimal.ZERO,BigDecimal::add)).isEqualByComparingTo(secondGroup.amount());
        assertThat(cashTitles.list(actor.getId(),owner.getId(),"2026-07",FinancialDirection.EXPENSE,open,CashActivity.FINANCING,homonym.getId(),0,20).totalItems()).isZero();
        assertThat(cashTitles.list(actor.getId(),owner.getId(),"2026-07",FinancialDirection.EXPENSE,open,null,categoryIds.get(other.getId()),0,20).totalItems()).isZero();
        assertThat(cashTitles.byCategory(actor.getId(),owner.getId(),"2026-08",FinancialDirection.EXPENSE,realized,null,0,20).items().getFirst().amount()).isEqualByComparingTo("3.40");
        assertThat(cashTitles.byCategory(actor.getId(),owner.getId(),"2026-07",FinancialDirection.EXPENSE,realized,null,0,20).totalItems()).isZero();
        var route="/api/companies/"+owner.getId()+"/financial-reports/monthly-cash-totals";var principal=new com.finemp.security.UserAccountPrincipal(actor);
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(route+"/by-category").with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(principal)).param("month","2026-07").param("direction","EXPENSE").param("state","OPEN").param("activity","INVESTING"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("Cache-Control","no-store"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.totalItems").value(1)).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items[0].amount").value("2.44"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(route+"/titles").with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(principal)).param("month","2026-07").param("direction","EXPENSE").param("state","OPEN").param("categoryId",homonym.getId().toString()).param("size","1"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.totalItems").value(2)).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items.length()").value(1));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(route+"/titles").with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(principal)).param("month","2026-07").param("direction","EXPENSE").param("state","OPEN").param("categoryId","invalid"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isBadRequest());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(route.replace(owner.getId().toString(),other.getId().toString())+"/by-category").with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(principal)).param("month","2026-07").param("direction","EXPENSE").param("state","OPEN"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isForbidden());
    }
    @Test void operationalDreSeparatesCompetenceAndSettlementAcrossYearsAndCompanies(){
        var original=categories.findById(categoryIds.get(owner.getId())).orElseThrow();var parent=categories.findById(original.getParentId()).orElseThrow();
        jdbc.update("UPDATE financial_categories SET dre_line='DCOM' WHERE id=?",parent.getId());
        jdbc.update("UPDATE financial_entries SET competence='2026-12',payment_date=DATE '2027-01-05',actual_paid_amount=1.01 WHERE id=?",entry.getId());
        var incomeGroup=categories.saveAndFlush(FinancialCategory.group(owner,FinancialDirection.INCOME,1,"Synthetic DRE income"));
        var incomeCategory=categories.saveAndFlush(FinancialCategory.subcategory(incomeGroup,1,"Synthetic DRE revenue"));var date=LocalDate.of(2026,7,1);
        entries.saveAndFlush(new FinancialEntry(owner,new FinancialEntryValues(FinancialDirection.INCOME,"Synthetic DRE income",new BigDecimal("2.34"),date,date,YearMonth.of(2026,12),date,LocalDate.of(2027,1,1),new BigDecimal("2.30"),bank.getId(),incomeCategory.getId(),null,null,null,"","",""),actor.getId()));
        var override=categories.saveAndFlush(FinancialCategory.subcategory(parent,2,"Synthetic DRE override"));jdbc.update("UPDATE financial_categories SET dre_line='DADM' WHERE id=?",override.getId());
        var discount=entry(owner,bank);jdbc.update("UPDATE financial_entries SET category_id=?,nominal_amount=3.45,competence='2027-01',payment_date=DATE '2026-12-31',actual_paid_amount=3.40 WHERE id=?",override.getId(),discount.getId());
        var excluded=categories.saveAndFlush(FinancialCategory.subcategory(parent,3,"Synthetic excluded"));jdbc.update("UPDATE financial_categories SET dre_line='NAO' WHERE id=?",excluded.getId());
        var nao=entry(owner,bank);jdbc.update("UPDATE financial_entries SET category_id=?,nominal_amount=4.00,competence='2026-12',payment_date=DATE '2027-01-01',actual_paid_amount=4.01 WHERE id=?",excluded.getId(),nao.getId());
        jdbc.update("UPDATE financial_entries SET competence='2026-12',nominal_amount=999.99,payment_date=DATE '2027-01-01',actual_paid_amount=888.88 WHERE id=?",foreignEntry.getId());
        var december=operationalDre.report(actor.getId(),owner.getId(),"2026-12");var january=operationalDre.report(actor.getId(),owner.getId(),"2027-01");
        assertThat(december.partial()).isTrue();assertThat(december.coverage()).containsExactly("FINANCIAL_ENTRIES");assertThat(december.companyId()).isEqualTo(owner.getId());assertThat(december.lines()).hasSize(12);
        assertThat(dreLine(december,OperationalDreLine.REC).competenceAmount()).isEqualByComparingTo("2.34");
        assertThat(dreLine(december,OperationalDreLine.DCOM).competenceAmount()).isEqualByComparingTo("-1.00");
        assertThat(dreLine(december,OperationalDreLine.RFIN).settlementDifference()).isEqualByComparingTo("0.05");
        assertThat(dreLine(december,OperationalDreLine.DADM).amount()).isEqualByComparingTo("0.00");
        assertThat(dreLine(january,OperationalDreLine.DADM).competenceAmount()).isEqualByComparingTo("-3.45");
        assertThat(dreLine(january,OperationalDreLine.DFIN).settlementDifference()).isEqualByComparingTo("-0.05");
        for(var report:List.of(december,january))assertThat(report.lines()).allSatisfy(line->assertThat(line.amount()).isEqualByComparingTo(line.competenceAmount().add(line.settlementDifference())));
        assertThat(december.lines().stream().map(com.finemp.finance.reporting.OperationalDreMonthlyReadService.Line::amount).reduce(BigDecimal.ZERO,BigDecimal::add)).isEqualByComparingTo("1.39");
        assertThat(january.lines().stream().map(com.finemp.finance.reporting.OperationalDreMonthlyReadService.Line::amount).reduce(BigDecimal.ZERO,BigDecimal::add)).isEqualByComparingTo("-3.50");
        assertThat(operationalDre.report(actor.getId(),owner.getId(),"9999-12").lines()).allSatisfy(line->assertThat(line.amount()).isEqualTo(new BigDecimal("0.00")));
        for(String invalid:List.of("0000-01","2026-13","2026-1"))assertThatThrownBy(()->operationalDre.report(actor.getId(),owner.getId(),invalid)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->operationalDre.report(actor.getId(),other.getId(),"2026-12")).isInstanceOf(OrganizationAccessDeniedException.class);
        jdbc.update("DELETE FROM company_access_grant_permissions WHERE company_access_grant_id IN (SELECT id FROM company_access_grants WHERE user_account_id=?)",actor.getId());
        assertThatThrownBy(()->operationalDre.report(actor.getId(),owner.getId(),"2026-12")).isInstanceOf(OrganizationAccessDeniedException.class);
    }
    @Test void operationalDreHttpRequiresExplicitMonthAndFinancialAccess()throws Exception{
        jdbc.update("UPDATE financial_entries SET nominal_amount=1.23,competence='2026-12',payment_date=DATE '2027-01-01',actual_paid_amount=1.24 WHERE id=?",entry.getId());
        var route="/api/companies/"+owner.getId()+"/financial-reports/operational-dre";var principal=new com.finemp.security.UserAccountPrincipal(actor);
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(route).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(principal)).param("month","2026-12"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("Cache-Control","no-store"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.companyId").value(owner.getId().toString())).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.month").value("2026-12"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.partial").value(true)).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.coverage[0]").value("FINANCIAL_ENTRIES"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.subtotals.ebitda").value("-1.23")).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.subtotals.netResult").value("-1.23"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.lines.length()").value(12)).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.lines[4].line").value("DADM"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.lines[4].competenceAmount").value("-1.23")).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.lines[4].settlementDifference").value("0.00"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(route).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(principal)).param("month","2027-01"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.lines[10].line").value("DFIN"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.lines[10].settlementDifference").value("-0.01"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(route).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(principal)))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isBadRequest());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(route).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(principal)).param("month","2026-13"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isBadRequest()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.code").value("INVALID_OPERATIONAL_DRE"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(route.replace(owner.getId().toString(),other.getId().toString())).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(principal)).param("month","2026-12"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isForbidden());
        jdbc.update("DELETE FROM company_access_grant_permissions WHERE company_access_grant_id IN (SELECT id FROM company_access_grants WHERE user_account_id=?)",actor.getId());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(route).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(principal)).param("month","2026-12"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isForbidden()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.code").value("OPERATIONAL_DRE_ACCESS_DENIED"));
    }
    @Test void dreTraceKeepsTwoEffectsPerTitleAndMatchesCanonicalMonthlyLines()throws Exception{
        var original=categories.findById(categoryIds.get(owner.getId())).orElseThrow();var parent=categories.findById(original.getParentId()).orElseThrow();
        jdbc.update("UPDATE financial_categories SET dre_line='DFIN' WHERE id=?",parent.getId());
        jdbc.update("UPDATE financial_entries SET payment_date=DATE '2026-07-03',actual_paid_amount=1.01 WHERE id=?",entry.getId());
        var expenseCategory=categories.saveAndFlush(FinancialCategory.subcategory(parent,2,"Synthetic trace cost"));jdbc.update("UPDATE financial_categories SET dre_line='CUS' WHERE id=?",expenseCategory.getId());
        var discount=entry(owner,bank);jdbc.update("UPDATE financial_entries SET category_id=?,nominal_amount=2.34,competence='2026-06',payment_date=DATE '2026-07-01',actual_paid_amount=2.30 WHERE id=?",expenseCategory.getId(),discount.getId());
        var incomeGroup=categories.saveAndFlush(FinancialCategory.group(owner,FinancialDirection.INCOME,1,"Synthetic trace income"));var incomeCategory=categories.saveAndFlush(FinancialCategory.subcategory(incomeGroup,1,"Synthetic trace revenue"));var date=LocalDate.of(2026,7,1);
        entries.saveAndFlush(new FinancialEntry(owner,new FinancialEntryValues(FinancialDirection.INCOME,"Synthetic trace income",new BigDecimal("2.34"),date,date,YearMonth.of(2025,12),date,date,new BigDecimal("2.30"),bank.getId(),incomeCategory.getId(),null,null,null,"","",""),actor.getId()));
        var excluded=categories.saveAndFlush(FinancialCategory.subcategory(parent,3,"Synthetic trace excluded"));jdbc.update("UPDATE financial_categories SET dre_line='NAO' WHERE id=?",excluded.getId());
        var nao=entry(owner,bank);jdbc.update("UPDATE financial_entries SET category_id=?,payment_date=DATE '2026-07-01',actual_paid_amount=999.99 WHERE id=?",excluded.getId(),nao.getId());
        jdbc.update("UPDATE financial_entries SET nominal_amount=999.99,payment_date=DATE '2026-07-01',actual_paid_amount=888.88 WHERE id=?",foreignEntry.getId());
        var all=dreEffects.list(actor.getId(),owner.getId(),"2026-07",null,0,100);
        assertThat(all.totalItems()).isEqualTo(4);assertThat(all.partial()).isTrue();assertThat(all.coverage()).containsExactly("FINANCIAL_ENTRIES");assertThat(all.companyId()).isEqualTo(owner.getId());
        var originalEffects=all.items().stream().filter(e->e.entryId().equals(entry.getId())).toList();assertThat(originalEffects).hasSize(2);
        assertThat(originalEffects).extracting(com.finemp.finance.reporting.OperationalDreEffectReadService.View::source).containsExactly(com.finemp.finance.reporting.OperationalDreEffectReadService.Source.COMPETENCE,com.finemp.finance.reporting.OperationalDreEffectReadService.Source.SETTLEMENT_DIFFERENCE);
        assertThat(originalEffects).extracting(com.finemp.finance.reporting.OperationalDreEffectReadService.View::amount).containsExactly(new BigDecimal("-1.00"),new BigDecimal("-0.01"));
        var monthly=operationalDre.report(actor.getId(),owner.getId(),"2026-07");
        for(var line:monthly.lines()){
            var detail=dreEffects.list(actor.getId(),owner.getId(),"2026-07",line.line(),0,100);
            assertThat(detail.items().stream().map(com.finemp.finance.reporting.OperationalDreEffectReadService.View::amount).reduce(BigDecimal.ZERO,BigDecimal::add)).isEqualByComparingTo(line.amount());
        }
        var page0=dreEffects.list(actor.getId(),owner.getId(),"2026-07",OperationalDreLine.DFIN,0,1);var page1=dreEffects.list(actor.getId(),owner.getId(),"2026-07",OperationalDreLine.DFIN,1,1);var page2=dreEffects.list(actor.getId(),owner.getId(),"2026-07",OperationalDreLine.DFIN,2,1);
        assertThat(page0.totalItems()).isEqualTo(3);assertThat(page0.totalPages()).isEqualTo(3);
        assertThat(List.of(page0.items().getFirst(),page1.items().getFirst(),page2.items().getFirst())).doesNotHaveDuplicates();
        assertThat(page0.items().getFirst().amount().add(page1.items().getFirst().amount()).add(page2.items().getFirst().amount())).isEqualByComparingTo(dreLine(monthly,OperationalDreLine.DFIN).amount());
        assertThat(dreEffects.list(actor.getId(),owner.getId(),"2026-07",OperationalDreLine.NAO,0,20).totalItems()).isZero();
        assertThat(dreEffects.list(actor.getId(),owner.getId(),"2025-12",OperationalDreLine.REC,0,20).items().getFirst().amount()).isEqualTo(new BigDecimal("2.34"));
        assertThat(dreEffects.list(actor.getId(),owner.getId(),"9999-12",null,0,20).totalItems()).isZero();
        assertThatThrownBy(()->dreEffects.list(actor.getId(),other.getId(),"2026-07",null,0,20)).isInstanceOf(OrganizationAccessDeniedException.class);
        assertThatThrownBy(()->dreEffects.list(actor.getId(),owner.getId(),"0000-01",null,0,20)).isInstanceOf(IllegalArgumentException.class);
        var route="/api/companies/"+owner.getId()+"/financial-reports/operational-dre/effects";var principal=new com.finemp.security.UserAccountPrincipal(actor);
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(route).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(principal)).param("month","2026-07").param("line","DFIN").param("size","1"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("Cache-Control","no-store"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.totalItems").value(3)).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items.length()").value(1))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items[0].amount").isString()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.partial").value(true));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(route).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(principal)).param("month","2026-07").param("line","invalid"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isBadRequest());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(route).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(principal)).param("month","2026-07").param("size","101"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isBadRequest());
        jdbc.update("DELETE FROM company_access_grant_permissions WHERE company_access_grant_id IN (SELECT id FROM company_access_grants WHERE user_account_id=?)",actor.getId());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(route).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(principal)).param("month","2026-07"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isForbidden());
    }
    private com.finemp.finance.reporting.OperationalDreMonthlyReadService.Line dreLine(com.finemp.finance.reporting.OperationalDreMonthlyReadService.Report report,OperationalDreLine line){return report.lines().stream().filter(l->l.line()==line).findFirst().orElseThrow();}
    @Test void agingBandsCarryTheirShareOfTheOpenTotal()throws Exception{
        var base=LocalDate.of(2026,7,1);var late=entry(owner,bank);var future=entry(owner,bank);
        jdbc.update("UPDATE financial_entries SET nominal_amount=2.00,due_date=? WHERE id=?",base.minusDays(10),late.getId());
        jdbc.update("UPDATE financial_entries SET nominal_amount=7.00,due_date=? WHERE id=?",base.plusDays(40),future.getId());
        // Total em aberto: 1,00 (vence hoje) + 2,00 (vencido 1–30) + 7,00 (a vencer 31–60) = 10,00.
        var report=aging.report(actor.getId(),owner.getId(),FinancialDirection.EXPENSE,base,com.finemp.finance.reporting.OpenTitlesAgingService.Scope.ALL);
        java.util.function.Function<com.finemp.finance.reporting.OpenTitlesAgingService.Band,BigDecimal> share=band->report.bands().stream().filter(b->b.band()==band).findFirst().orElseThrow().percent();
        assertThat(share.apply(com.finemp.finance.reporting.OpenTitlesAgingService.Band.DUE_0_30)).isEqualByComparingTo("10.0");
        assertThat(share.apply(com.finemp.finance.reporting.OpenTitlesAgingService.Band.OVERDUE_1_30)).isEqualByComparingTo("20.0");
        assertThat(share.apply(com.finemp.finance.reporting.OpenTitlesAgingService.Band.DUE_31_60)).isEqualByComparingTo("70.0");
        assertThat(share.apply(com.finemp.finance.reporting.OpenTitlesAgingService.Band.OVERDUE_OVER_90)).isEqualByComparingTo("0.0");
        assertThat(report.overduePercent()).isEqualByComparingTo("20.0");
        var empty=aging.report(actor.getId(),owner.getId(),FinancialDirection.INCOME,base,com.finemp.finance.reporting.OpenTitlesAgingService.Scope.ALL);
        assertThat(empty.bands()).allSatisfy(band->assertThat(band.percent()).isNull());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/companies/"+owner.getId()+"/financial-reports/open-titles/aging")
                .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(new com.finemp.security.UserAccountPrincipal(actor))).param("direction","EXPENSE").param("asOf","2026-07-01"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.bands[?(@.band=='DUE_31_60')].percent").value("70.0"));
    }
    @Test void openTitlesFilterByResultCenterSubtreeAcrossAgingListAndPartnerTotals()throws Exception{
        var root=UUID.randomUUID();var child=UUID.randomUUID();var sibling=UUID.randomUUID();var foreignCenter=UUID.randomUUID();var base=LocalDate.of(2026,7,1);
        jdbc.update("INSERT INTO operational_result_centers(id,company_id,parent_id,code,name,search_name,sort_key,active,version,type) VALUES(?,?,NULL,'1','Synthetic Root','synthetic root','0001',true,0,'GROUP')",root,owner.getId());
        jdbc.update("INSERT INTO operational_result_centers(id,company_id,parent_id,code,name,search_name,sort_key,active,version,type) VALUES(?,?,?,'1.1','Synthetic Child','synthetic child','0001.0001',true,0,'ANALYTICAL')",child,owner.getId(),root);
        jdbc.update("INSERT INTO operational_result_centers(id,company_id,parent_id,code,name,search_name,sort_key,active,version,type) VALUES(?,?,NULL,'10','Synthetic Sibling','synthetic sibling','0010',true,0,'ANALYTICAL')",sibling,owner.getId());
        jdbc.update("INSERT INTO operational_result_centers(id,company_id,parent_id,code,name,search_name,sort_key,active,version,type) VALUES(?,?,NULL,'1','Synthetic Foreign','synthetic foreign','0001',true,0,'ANALYTICAL')",foreignCenter,other.getId());
        var inChild=entry(owner,bank);var inSibling=entry(owner,bank);
        jdbc.update("UPDATE financial_entries SET result_center_id=?,nominal_amount=10.00,due_date=? WHERE id=?",child,base.minusDays(5),inChild.getId());
        jdbc.update("UPDATE financial_entries SET result_center_id=?,nominal_amount=7.00,due_date=? WHERE id=?",sibling,base.plusDays(5),inSibling.getId());
        var all=com.finemp.finance.reporting.OpenTitlesAgingService.Scope.ALL;
        // "1" inclui "1.1", mas não "10" (prefixo com ponto), nem títulos sem centro.
        var aging=this.aging.report(actor.getId(),owner.getId(),FinancialDirection.EXPENSE,base,all,root);
        assertThat(aging.totalCount()).isEqualTo(1);assertThat(aging.totalAmount()).isEqualByComparingTo("10.00");
        assertThat(aging.overduePercent()).isEqualByComparingTo("100.0");
        var list=openTitles.list(actor.getId(),owner.getId(),FinancialDirection.EXPENSE,base,all,null,null,false,root,0,10);
        assertThat(list.items()).extracting(com.finemp.finance.reporting.OpenTitlesReadService.View::id).containsExactly(inChild.getId());
        assertThat(openTitles.byPartner(actor.getId(),owner.getId(),FinancialDirection.EXPENSE,base,all,null,root,0,10).items().getFirst().nominalAmount()).isEqualByComparingTo("10.00");
        assertThat(this.aging.report(actor.getId(),owner.getId(),FinancialDirection.EXPENSE,base,all,sibling).totalAmount()).isEqualByComparingTo("7.00");
        assertThat(this.aging.report(actor.getId(),owner.getId(),FinancialDirection.EXPENSE,base,all,sibling).overduePercent()).isEqualByComparingTo("0.0");
        // Sem centro: tudo, com o percentual de vencidos do total (10,00 + 1,00 sem centro vencido) ÷ 18,00.
        var unfiltered=this.aging.report(actor.getId(),owner.getId(),FinancialDirection.EXPENSE,base,all);
        assertThat(unfiltered.totalAmount()).isEqualByComparingTo("18.00");
        assertThat(unfiltered.overduePercent()).isEqualByComparingTo(unfiltered.overdueAmount().multiply(new BigDecimal("100")).divide(new BigDecimal("18.00"),1,java.math.RoundingMode.HALF_UP));
        assertThatThrownBy(()->this.aging.report(actor.getId(),owner.getId(),FinancialDirection.EXPENSE,base,all,foreignCenter)).isInstanceOf(SaasResourceNotFoundException.class);
        assertThat(this.aging.report(actor.getId(),owner.getId(),FinancialDirection.INCOME,base,all).overduePercent()).isNull();
        var route="/api/companies/"+owner.getId()+"/financial-reports/open-titles";
        var principal=org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(new com.finemp.security.UserAccountPrincipal(actor));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(route+"/aging").with(principal).param("direction","EXPENSE").param("asOf","2026-07-01").param("resultCenterId",root.toString()))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.totalAmount").value("10.00"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.overduePercent").value("100.0"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(route).with(principal).param("direction","EXPENSE").param("asOf","2026-07-01").param("resultCenterId",sibling.toString()))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items[0].id").value(inSibling.getId().toString()));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(route+"/by-partner").with(principal).param("direction","EXPENSE").param("asOf","2026-07-01").param("resultCenterId",foreignCenter.toString()))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isNotFound());
    }
    @Test void openTitlesListCarriesPartnerAndResultCenterNamesOfTheSameCompany()throws Exception{
        var named=partners.saveAndFlush(new BusinessPartner(owner,new BusinessPartnerProfile(PartnerPersonType.LEGAL_ENTITY,"12ABC34501DE35","Synthetic Legal Name","Synthetic Trade",PartnerRole.BOTH,"","","","","","","","","","","","","","",true)));
        var plain=partner(owner,"98ZYX76543WV39",true);var center=UUID.randomUUID();var base=LocalDate.of(2026,7,1);
        jdbc.update("INSERT INTO operational_result_centers(id,company_id,parent_id,code,name,search_name,sort_key,active,version,type) VALUES(?,?,NULL,'7','Synthetic Center','synthetic center','0007',true,0,'ANALYTICAL')",center,owner.getId());
        var withNames=entry(owner,bank);var withPlainPartner=entry(owner,bank);
        jdbc.update("UPDATE financial_entries SET partner_id=?,result_center_id=?,due_date=? WHERE id=?",named.getId(),center,base.minusDays(2),withNames.getId());
        jdbc.update("UPDATE financial_entries SET partner_id=?,due_date=? WHERE id=?",plain.getId(),base.minusDays(1),withPlainPartner.getId());
        var items=openTitles.list(actor.getId(),owner.getId(),FinancialDirection.EXPENSE,base,com.finemp.finance.reporting.OpenTitlesAgingService.Scope.ALL,0,10).items();
        var first=items.stream().filter(i->i.id().equals(withNames.getId())).findFirst().orElseThrow();
        assertThat(first.partnerName()).isEqualTo("Synthetic Trade");assertThat(first.resultCenterCode()).isEqualTo("7");assertThat(first.resultCenterName()).isEqualTo("Synthetic Center");
        var second=items.stream().filter(i->i.id().equals(withPlainPartner.getId())).findFirst().orElseThrow();
        assertThat(second.partnerName()).isEqualTo("Synthetic homonym");assertThat(second.resultCenterCode()).isNull();assertThat(second.resultCenterName()).isNull();
        var unassigned=items.stream().filter(i->i.id().equals(entry.getId())).findFirst().orElseThrow();assertThat(unassigned.partnerName()).isNull();
        // Nomes nunca vêm de outra Company, mesmo com o mesmo documento.
        var foreignPartner=partner(other,"12ABC34501DE35",true);jdbc.update("UPDATE financial_entries SET partner_id=? WHERE id=?",foreignPartner.getId(),foreignEntry.getId());
        assertThat(items).noneMatch(i->i.id().equals(foreignEntry.getId()));
        var route="/api/companies/"+owner.getId()+"/financial-reports/open-titles";
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(route).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(new com.finemp.security.UserAccountPrincipal(actor))).param("direction","EXPENSE").param("asOf","2026-07-01").param("partnerId",named.getId().toString()))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items[0].partnerName").value("Synthetic Trade"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items[0].resultCenterCode").value("7")).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items[0].resultCenterName").value("Synthetic Center"));
    }
    @Test void partnerSubtotalsSeparateHomonymsKeepUnassignedAndApplyTheSameFilters()throws Exception{
        var a=partner(owner,"12ABC34501DE35",true);var b=partner(owner,"98ZYX76543WV39",false);var foreign=partner(other,"12ABC34501DE35",true);
        var first=entry(owner,bank);var secondEntry=entry(owner,bank);var third=entry(owner,bank);var base=LocalDate.of(2026,7,1);
        jdbc.update("UPDATE financial_entries SET partner_id=?,nominal_amount=1.23,due_date=?,payment_date=? WHERE id=?",a.getId(),base.minusDays(31),base.plusDays(1),first.getId());
        jdbc.update("UPDATE financial_entries SET document_number='SYNTHETIC-DOC-41',document_date=? WHERE id=?",base.minusDays(40),first.getId());
        jdbc.update("UPDATE financial_entries SET partner_id=?,nominal_amount=0.10,due_date=?,competence='2026-08' WHERE id=?",a.getId(),base.plusDays(31),secondEntry.getId());
        jdbc.update("UPDATE financial_entries SET partner_id=?,nominal_amount=2.34 WHERE id=?",b.getId(),third.getId());
        jdbc.update("UPDATE financial_entries SET partner_id=?,nominal_amount=999.99 WHERE id=?",foreign.getId(),foreignEntry.getId());
        var scope=com.finemp.finance.reporting.OpenTitlesAgingService.Scope.ALL;
        var result=openTitles.byPartner(actor.getId(),owner.getId(),FinancialDirection.EXPENSE,base,scope,null,0,10);
        assertThat(result.totalItems()).isEqualTo(3);assertThat(result.items()).hasSize(3);
        assertThat(result.items().stream().map(com.finemp.finance.reporting.OpenTitlesReadService.PartnerTotal::nominalAmount).reduce(BigDecimal.ZERO,BigDecimal::add)).isEqualByComparingTo("4.67");
        var subtotal=result.items().stream().filter(g->a.getId().equals(g.partnerId())).findFirst().orElseThrow();assertThat(subtotal.titleCount()).isEqualTo(2);assertThat(subtotal.nominalAmount()).isEqualByComparingTo("1.33");
        var detail=openTitles.list(actor.getId(),owner.getId(),FinancialDirection.EXPENSE,base,scope,null,a.getId(),false,0,10);
        assertThat(detail.totalItems()).isEqualTo(subtotal.titleCount());assertThat(detail.items().stream().map(com.finemp.finance.reporting.OpenTitlesReadService.View::nominalAmount).reduce(BigDecimal.ZERO,BigDecimal::add)).isEqualByComparingTo(subtotal.nominalAmount());
        var nextPage=openTitles.list(actor.getId(),owner.getId(),FinancialDirection.EXPENSE,base,scope,null,a.getId(),false,1,1);assertThat(nextPage.totalItems()).isEqualTo(2);assertThat(nextPage.items().getFirst().id()).isEqualTo(secondEntry.getId());
        assertThat(openTitles.list(actor.getId(),owner.getId(),FinancialDirection.EXPENSE,base,scope,null,foreign.getId(),false,0,10).totalItems()).isZero();
        var unassigned=openTitles.list(actor.getId(),owner.getId(),FinancialDirection.EXPENSE,base,scope,null,null,true,0,10);assertThat(unassigned.totalItems()).isEqualTo(1);assertThat(unassigned.items().getFirst().id()).isEqualTo(entry.getId());
        assertThat(result.items().getLast().partnerId()).isNull();assertThat(result.items().getLast().nominalAmount()).isEqualByComparingTo("1.00");
        assertThat(openTitles.byPartner(actor.getId(),owner.getId(),FinancialDirection.EXPENSE,base,scope,null,2,1).items().getFirst().partnerId()).isNull();
        var late=openTitles.byPartner(actor.getId(),owner.getId(),FinancialDirection.EXPENSE,base,scope,com.finemp.finance.reporting.OpenTitlesAgingService.Band.OVERDUE_31_60,0,10);
        assertThat(late.totalItems()).isEqualTo(1);assertThat(late.items().getFirst().nominalAmount()).isEqualByComparingTo("1.23");
        var comp=openTitles.byPartner(actor.getId(),owner.getId(),FinancialDirection.EXPENSE,base,com.finemp.finance.reporting.OpenTitlesAgingService.Scope.COMPETENCE,null,0,10);
        assertThat(comp.items().stream().filter(g->a.getId().equals(g.partnerId())).findFirst().orElseThrow().nominalAmount()).isEqualByComparingTo("1.23");
        assertThatThrownBy(()->openTitles.byPartner(actor.getId(),other.getId(),FinancialDirection.EXPENSE,base,scope,null,0,10)).isInstanceOf(OrganizationAccessDeniedException.class);
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/companies/"+owner.getId()+"/financial-reports/open-titles/by-partner").with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(new com.finemp.security.UserAccountPrincipal(actor))).param("direction","EXPENSE").param("asOf","2026-07-01").param("band","OVERDUE_31_60"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items[0].nominalAmount").value("1.23"));
        String route="/api/companies/"+owner.getId()+"/financial-reports/open-titles";
        var principal=org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(new com.finemp.security.UserAccountPrincipal(actor));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(route).with(principal).param("direction","EXPENSE").param("asOf","2026-07-01").param("partnerId",a.getId().toString()).param("band","OVERDUE_31_60"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.totalItems").value(1)).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items[0].id").value(first.getId().toString()))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items[0].documentNumber").value("SYNTHETIC-DOC-41"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items[0].documentDate").value(base.minusDays(40).toString()))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items[0].categoryId").value(categoryIds.get(owner.getId()).toString()))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items[0].nominalAmount").value("1.23"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(route).with(principal).param("direction","EXPENSE").param("asOf","2026-07-01").param("partnerId",a.getId().toString()).param("unassignedPartner","true"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isBadRequest());
    }
    BusinessPartner partner(Company company,String document,boolean active){return partners.saveAndFlush(new BusinessPartner(company,new BusinessPartnerProfile(PartnerPersonType.LEGAL_ENTITY,document,"Synthetic homonym","",PartnerRole.BOTH,"","","","","","","","","","","","","","",active)));}
    @Test void presentationHttpRequiresExplicitInputsAndReturnsExactPartialBlocks()throws Exception{
        String route="/api/companies/"+owner.getId()+"/financial-reports/presentation-snapshot";
        var principal=org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(new com.finemp.security.UserAccountPrincipal(actor));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(route).with(principal).param("month","2026-07").param("asOf","2026-07-31").param("scope","ALL"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("Cache-Control","no-store"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.partial").value(true))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.cashYear.totalOpenExpense").value("1.00"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.operationalDre.coverage[0]").value("FINANCIAL_ENTRIES"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.operationalDre.lines[4].amount").value("-1.00"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.payables.totalAmount").value("1.00"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.indicators.percentUnit").value("PERCENT"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.indicators.cash.generation").value("0.00"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.indicators.dre.netMargin.numerator").value("-1.00"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.indicators.dre.netMargin.availability").value("UNAVAILABLE_BASE"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.receivables.totalAmount").value("0.00"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(route).with(principal).param("month","2026-07").param("asOf","2026-07-31"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isBadRequest());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(route).with(principal).param("month","0000-07").param("asOf","2026-07-31").param("scope","ALL"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isBadRequest());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/companies/"+other.getId()+"/financial-reports/presentation-snapshot").with(principal).param("month","2026-07").param("asOf","2026-07-31").param("scope","ALL"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isForbidden());
    }
    @Test void presentationRequiresExplicitParametersPermissionAndConsistentIsolation(){
        var scope=com.finemp.finance.reporting.OpenTitlesAgingService.Scope.ALL;var date=LocalDate.of(2026,7,31);
        assertThatThrownBy(()->presentation.snapshot(actor.getId(),other.getId(),"2026-07",date,scope)).isInstanceOf(OrganizationAccessDeniedException.class);
        assertThatThrownBy(()->presentation.snapshot(actor.getId(),owner.getId(),null,date,scope)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->presentation.snapshot(actor.getId(),owner.getId(),"2026-07",null,scope)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->presentation.snapshot(actor.getId(),owner.getId(),"2026-07",date,null)).isInstanceOf(IllegalArgumentException.class);
        var weak=new TransactionTemplate(transactions);weak.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED);
        assertThatThrownBy(()->weak.execute(status->presentation.snapshot(actor.getId(),owner.getId(),"2026-07",date,scope))).isInstanceOf(IllegalStateException.class);
    }
    @Test void reconciliationLinksPaidEntriesAndSettlesOpenEntriesFromTheStatement() {
        var paid=entry(owner,bank);jdbc.update("UPDATE financial_entries SET payment_date=DATE '2026-07-01' WHERE id=?",paid.getId());
        var paidStatement=save(owner,bank,value("-1.00","Paid candidate","reconcile-paid"));
        var paidResult=reconciliations.reconcile(actor.getId(),owner.getId(),UUID.randomUUID(),paidStatement.getId(),0L,paid.getId(),0L);
        assertThat(paidResult.entryVersion()).isZero();
        assertThat(jdbc.queryForObject("SELECT status FROM financial_bank_statement_items WHERE id=?",String.class,paidStatement.getId())).isEqualTo("RECONCILED");
        assertThat(jdbc.queryForObject("SELECT linked_entry_id FROM financial_bank_statement_items WHERE id=?",UUID.class,paidStatement.getId())).isEqualTo(paid.getId());
        assertThat(jdbc.queryForObject("SELECT payment_date FROM financial_entries WHERE id=?",LocalDate.class,paid.getId())).isEqualTo(LocalDate.of(2026,7,1));

        var open=entry(owner,second);var openStatement=save(owner,bank,value("-1.00","Open candidate","reconcile-open"));
        var openResult=reconciliations.reconcile(actor.getId(),owner.getId(),UUID.randomUUID(),openStatement.getId(),0L,open.getId(),0L);
        assertThat(openResult.entryVersion()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT payment_date FROM financial_entries WHERE id=?",LocalDate.class,open.getId())).isEqualTo(LocalDate.of(2026,7,1));
        assertThat(jdbc.queryForObject("SELECT bank_account_id FROM financial_entries WHERE id=?",UUID.class,open.getId())).isEqualTo(bank.getId());
        assertThat(jdbc.queryForObject("SELECT linked_entry_id FROM financial_bank_statement_items WHERE id=?",UUID.class,openStatement.getId())).isEqualTo(open.getId());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM access_audit_events WHERE company_id=? AND action='FINANCIAL_STATEMENT_RECONCILED'",Long.class,owner.getId())).isEqualTo(2);
    }

    @Test void createFromStatementMustCreateSettleAndLinkAtomicallyAndReplaySafely() {
        var statement=save(owner,bank,value("-12.34","Café em São Paulo","create-from-statement"));
        var category=categoryIds.get(owner.getId());var command=UUID.randomUUID();
        var data=new StatementReconciliationCommandService.CreateEntryData("Café em São Paulo",LocalDate.of(2026,7,1),LocalDate.of(2026,7,1),YearMonth.of(2026,7),
                LocalDate.of(2026,7,1),category,null,null,null,"Pix","DOC-1","");
        var result=reconciliations.createEntry(actor.getId(),owner.getId(),command,statement.getId(),0L,data);
        assertThat(reconciliations.createEntry(actor.getId(),owner.getId(),command,statement.getId(),0L,data)).isEqualTo(result);
        var created=entries.findById(result.entryId()).orElseThrow().getValues();
        assertThat(created.direction()).isEqualTo(FinancialDirection.EXPENSE);assertThat(created.nominalAmount()).isEqualByComparingTo("12.34");
        assertThat(created.paymentDate()).isEqualTo(LocalDate.of(2026,7,1));assertThat(created.bankAccountId()).isEqualTo(bank.getId());
        assertThat(created.description()).isEqualTo("Café em São Paulo");
        assertThat(jdbc.queryForObject("SELECT linked_entry_id FROM financial_bank_statement_items WHERE id=?",UUID.class,statement.getId())).isEqualTo(result.entryId());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM financial_entry_events WHERE company_id=? AND entry_id=?",Long.class,owner.getId(),result.entryId())).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM financial_statement_action_receipts WHERE company_id=? AND command_id=?",Long.class,owner.getId(),command)).isEqualTo(1);
    }

    @Test void reconciliationMustRejectNonCandidatesAndClosedStatementPeriodsWithoutPartialChanges() {
        var statement=save(owner,bank,value("-2.00","Mismatch","not-candidate"));
        assertThatThrownBy(()->reconciliations.reconcile(actor.getId(),owner.getId(),UUID.randomUUID(),statement.getId(),0L,entry.getId(),0L))
                .isInstanceOfSatisfying(StatementActionConflictException.class,error->assertThat(error.getReason()).isEqualTo(StatementActionConflictException.Reason.NOT_A_CANDIDATE));
        assertThat(statements.findById(statement.getId()).orElseThrow().getStatus()).isEqualTo(StatementStatus.PENDING);
        jdbc.update("INSERT INTO financial_periods(id,company_id,period,closed,version,updated_by,updated_at) VALUES(?,?,'2026-07',true,0,?,now())",UUID.randomUUID(),owner.getId(),actor.getId());
        var matching=save(owner,bank,value("-1.00","Closed period","closed-reconcile"));
        assertThatThrownBy(()->reconciliations.reconcile(actor.getId(),owner.getId(),UUID.randomUUID(),matching.getId(),0L,entry.getId(),0L))
                .isInstanceOf(com.finemp.finance.period.FinancialPeriodClosedException.class);
        assertThat(statements.findById(matching.getId()).orElseThrow().getStatus()).isEqualTo(StatementStatus.PENDING);
        assertThat(entries.findById(entry.getId()).orElseThrow().getValues().paymentDate()).isNull();
    }

    // #698: desconciliar remove só o vínculo e preserva lançamento, baixa e saldos (decisão homologada na #197).
    String entrySnapshot(UUID id){return jdbc.queryForObject("SELECT to_jsonb(e)::text FROM financial_entries e WHERE id=?",String.class,id);}
    long entryEvents(UUID id){return jdbc.queryForObject("SELECT count(*) FROM financial_entry_events WHERE entry_id=?",Long.class,id);}
    String statementStatus(UUID id){return jdbc.queryForObject("SELECT status FROM financial_bank_statement_items WHERE id=?",String.class,id);}
    UUID statementLink(UUID id){return jdbc.queryForObject("SELECT linked_entry_id FROM financial_bank_statement_items WHERE id=?",UUID.class,id);}

    @Test void unreconcileKeepsAnEntryThatWasAlreadyPaidExactlyAsItIs() {
        var paid=entry(owner,bank);jdbc.update("UPDATE financial_entries SET payment_date=DATE '2026-07-01',actual_paid_amount=1.00 WHERE id=?",paid.getId());
        var statement=save(owner,bank,value("-1.00","Paid before","unrec-paid"));
        var linked=reconciliations.reconcile(actor.getId(),owner.getId(),UUID.randomUUID(),statement.getId(),0L,paid.getId(),0L);
        var before=entrySnapshot(paid.getId());long events=entryEvents(paid.getId());

        var result=reconciliations.unreconcile(actor.getId(),owner.getId(),UUID.randomUUID(),statement.getId(),linked.itemVersion(),paid.getId());

        assertThat(statementStatus(statement.getId())).isEqualTo("PENDING");
        assertThat(statementLink(statement.getId())).isNull();
        assertThat(result.itemVersion()).isEqualTo(linked.itemVersion()+1);
        assertThat(result.entryId()).isEqualTo(paid.getId());
        assertThat(entrySnapshot(paid.getId())).isEqualTo(before);
        assertThat(entryEvents(paid.getId())).isEqualTo(events);
    }

    @Test void unreconcileKeepsTheSettlementMadeByTheReconciliationAndNeverReversesIt() {
        var open=entry(owner,bank);var statement=save(owner,bank,value("-1.00","Settled by reconciliation","unrec-open"));
        var linked=reconciliations.reconcile(actor.getId(),owner.getId(),UUID.randomUUID(),statement.getId(),0L,open.getId(),0L);
        assertThat(linked.entryVersion()).isEqualTo(1);
        var before=entrySnapshot(open.getId());long events=entryEvents(open.getId());

        var result=reconciliations.unreconcile(actor.getId(),owner.getId(),UUID.randomUUID(),statement.getId(),linked.itemVersion(),open.getId());

        assertThat(statementStatus(statement.getId())).isEqualTo("PENDING");
        assertThat(statementLink(statement.getId())).isNull();
        assertThat(entries.findById(open.getId()).orElseThrow().getValues().paymentDate()).isEqualTo(LocalDate.of(2026,7,1));
        assertThat(entrySnapshot(open.getId())).isEqualTo(before);
        assertThat(entryEvents(open.getId())).isEqualTo(events);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM financial_entry_events WHERE entry_id=? AND action='SETTLEMENT_REVERSED'",Long.class,open.getId())).isZero();
        assertThat(result.entryVersion()).isEqualTo(linked.entryVersion());
        // Sem vínculo, o movimento pode ser conciliado de novo com o mesmo lançamento (já pago).
        var again=reconciliations.reconcile(actor.getId(),owner.getId(),UUID.randomUUID(),statement.getId(),result.itemVersion(),open.getId(),linked.entryVersion());
        assertThat(statementLink(statement.getId())).isEqualTo(open.getId());
        assertThat(again.entryVersion()).isEqualTo(linked.entryVersion());
    }

    @Test void unreconcileIsIdempotentVersionedAndOnlyForReconciledItemsOfTheSameLink() {
        var statement=save(owner,bank,value("-1.00","Replay","unrec-replay"));
        var linked=reconciliations.reconcile(actor.getId(),owner.getId(),UUID.randomUUID(),statement.getId(),0L,entry.getId(),0L);
        var command=UUID.randomUUID();
        var result=reconciliations.unreconcile(actor.getId(),owner.getId(),command,statement.getId(),linked.itemVersion(),entry.getId());
        assertThat(reconciliations.unreconcile(actor.getId(),owner.getId(),command,statement.getId(),linked.itemVersion(),entry.getId())).isEqualTo(result);
        assertThatThrownBy(()->reconciliations.unreconcile(actor.getId(),owner.getId(),command,statement.getId(),result.itemVersion(),entry.getId()))
                .isInstanceOfSatisfying(StatementActionConflictException.class,e->assertThat(e.getReason()).isEqualTo(StatementActionConflictException.Reason.IDEMPOTENCY_MISMATCH));
        // Já pendente: estado inválido; versão desatualizada: conflito.
        assertThatThrownBy(()->reconciliations.unreconcile(actor.getId(),owner.getId(),UUID.randomUUID(),statement.getId(),result.itemVersion(),entry.getId()))
                .isInstanceOfSatisfying(StatementActionConflictException.class,e->assertThat(e.getReason()).isEqualTo(StatementActionConflictException.Reason.INVALID_STATE));
        var relinked=reconciliations.reconcile(actor.getId(),owner.getId(),UUID.randomUUID(),statement.getId(),result.itemVersion(),entry.getId(),1L);
        assertThatThrownBy(()->reconciliations.unreconcile(actor.getId(),owner.getId(),UUID.randomUUID(),statement.getId(),linked.itemVersion(),entry.getId()))
                .isInstanceOfSatisfying(StatementActionConflictException.class,e->assertThat(e.getReason()).isEqualTo(StatementActionConflictException.Reason.STALE_VERSION));
        // O vínculo informado precisa ser o atual.
        var otherEntry=entry(owner,bank);
        assertThatThrownBy(()->reconciliations.unreconcile(actor.getId(),owner.getId(),UUID.randomUUID(),statement.getId(),relinked.itemVersion(),otherEntry.getId()))
                .isInstanceOfSatisfying(StatementActionConflictException.class,e->assertThat(e.getReason()).isEqualTo(StatementActionConflictException.Reason.STALE_VERSION));
        assertThat(statementLink(statement.getId())).isEqualTo(entry.getId());
        // Ignorado também não desconcilia.
        var ignoredItem=save(owner,bank,value("-9.00","Ignored","unrec-ignored"));var ignored=ignores.ignore(actor.getId(),owner.getId(),UUID.randomUUID(),ignoredItem.getId(),0L);
        assertThatThrownBy(()->reconciliations.unreconcile(actor.getId(),owner.getId(),UUID.randomUUID(),ignoredItem.getId(),ignored.version(),entry.getId()))
                .isInstanceOfSatisfying(StatementActionConflictException.class,e->assertThat(e.getReason()).isEqualTo(StatementActionConflictException.Reason.INVALID_STATE));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM access_audit_events WHERE company_id=? AND action='FINANCIAL_STATEMENT_UNRECONCILED'",Long.class,owner.getId())).isEqualTo(1);
    }

    @Test void unreconcileIsIsolatedRequiresFreshPermissionAndFailsClosedOnClosedPeriods() {
        var statement=save(owner,bank,value("-1.00","Guards","unrec-guards"));
        var linked=reconciliations.reconcile(actor.getId(),owner.getId(),UUID.randomUUID(),statement.getId(),0L,entry.getId(),0L);
        // Outra Company: sem acesso; item de outra Company: inexistente para quem pede.
        assertThatThrownBy(()->reconciliations.unreconcile(actor.getId(),other.getId(),UUID.randomUUID(),statement.getId(),linked.itemVersion(),entry.getId())).isInstanceOf(OrganizationAccessDeniedException.class);
        var foreign=save(other,foreignBank,value("-1.00","Foreign","unrec-foreign"));
        jdbc.update("UPDATE financial_bank_statement_items SET status='RECONCILED',linked_entry_id=? WHERE id=?",foreignEntry.getId(),foreign.getId());
        assertThatThrownBy(()->reconciliations.unreconcile(actor.getId(),owner.getId(),UUID.randomUUID(),foreign.getId(),0L,foreignEntry.getId())).isInstanceOf(SaasResourceNotFoundException.class);
        assertThat(statementLink(foreign.getId())).isEqualTo(foreignEntry.getId());

        // Período fechado (mês do extrato e da baixa): nada muda.
        var period=UUID.randomUUID();
        jdbc.update("INSERT INTO financial_periods(id,company_id,period,closed,version,updated_by,updated_at) VALUES(?,?,'2026-07',true,0,?,now())",period,owner.getId(),actor.getId());
        assertThatThrownBy(()->reconciliations.unreconcile(actor.getId(),owner.getId(),UUID.randomUUID(),statement.getId(),linked.itemVersion(),entry.getId()))
                .isInstanceOf(com.finemp.finance.period.FinancialPeriodClosedException.class);
        assertThat(statementStatus(statement.getId())).isEqualTo("RECONCILED");
        jdbc.update("DELETE FROM financial_periods WHERE id=?",period);

        // Baixa em outro mês fechado também bloqueia.
        var paidLater=entry(owner,bank);jdbc.update("UPDATE financial_entries SET payment_date=DATE '2026-08-03',actual_paid_amount=1.00 WHERE id=?",paidLater.getId());
        var lateItem=save(owner,bank,value("-1.00","Paid later","unrec-late"));
        jdbc.update("UPDATE financial_bank_statement_items SET status='RECONCILED',linked_entry_id=? WHERE id=?",paidLater.getId(),lateItem.getId());
        jdbc.update("INSERT INTO financial_periods(id,company_id,period,closed,version,updated_by,updated_at) VALUES(?,?,'2026-08',true,0,?,now())",UUID.randomUUID(),owner.getId(),actor.getId());
        assertThatThrownBy(()->reconciliations.unreconcile(actor.getId(),owner.getId(),UUID.randomUUID(),lateItem.getId(),0L,paidLater.getId()))
                .isInstanceOf(com.finemp.finance.period.FinancialPeriodClosedException.class);
        assertThat(statementLink(lateItem.getId())).isEqualTo(paidLater.getId());

        // Permissão revogada na mesma sessão.
        jdbc.update("DELETE FROM company_access_grant_permissions WHERE company_access_grant_id IN (SELECT id FROM company_access_grants WHERE company_id=? AND user_account_id=?) AND permission='FINANCIAL_ENTRY_MANAGE'",owner.getId(),actor.getId());
        assertThatThrownBy(()->reconciliations.unreconcile(actor.getId(),owner.getId(),UUID.randomUUID(),statement.getId(),linked.itemVersion(),entry.getId())).isInstanceOf(OrganizationAccessDeniedException.class);
        assertThat(statementStatus(statement.getId())).isEqualTo("RECONCILED");
    }

    @Test void unreconcileAuditKeepsOnlyStatusLinkAndVersion() {
        var statement=save(owner,bank,value("-1.00","Memo sintético confidencial","unrec-audit"));
        var linked=reconciliations.reconcile(actor.getId(),owner.getId(),UUID.randomUUID(),statement.getId(),0L,entry.getId(),0L);
        var command=UUID.randomUUID();
        var result=reconciliations.unreconcile(actor.getId(),owner.getId(),command,statement.getId(),linked.itemVersion(),entry.getId());
        var row=jdbc.queryForMap("SELECT resource_type,resource_id,command_id,before_state::text AS before_state,after_state::text AS after_state FROM access_audit_events WHERE id=?",result.auditEventId());
        assertThat(row.get("resource_type")).isEqualTo("FINANCIAL_STATEMENT_ITEM");
        assertThat(row.get("resource_id")).isEqualTo(statement.getId());
        assertThat(row.get("command_id")).isEqualTo(command);
        assertThat(row.get("before_state").toString()).contains("RECONCILED").contains(entry.getId().toString());
        assertThat(row.get("after_state").toString()).contains("PENDING").doesNotContain(entry.getId().toString());
        for(var state:List.of(row.get("before_state").toString(),row.get("after_state").toString())){
            assertThat(state).doesNotContain("Memo").doesNotContain("1.00").doesNotContain("unrec-audit");
        }
    }

    @Test void unreconcileHttpRequiresCsrfStrictBodyAndReturnsTheReceipt() throws Exception {
        var statement=save(owner,bank,value("-1.00","Http","unrec-http"));
        var linked=reconciliations.reconcile(actor.getId(),owner.getId(),UUID.randomUUID(),statement.getId(),0L,entry.getId(),0L);
        var route="/api/companies/"+owner.getId()+"/statement-items/"+statement.getId()+"/unreconcile";
        var principal=org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(new com.finemp.security.UserAccountPrincipal(actor));
        var csrf=org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf();
        var body="{\"expectedStatementVersion\":"+linked.itemVersion()+",\"entryId\":\""+entry.getId()+"\"}";
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(route).with(principal)
                .header("Idempotency-Key",UUID.randomUUID()).contentType("application/json").content(body))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isForbidden());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(route).with(principal).with(csrf)
                .header("Idempotency-Key",UUID.randomUUID()).contentType("application/json").content(body.replace("}",",\"expectedEntryVersion\":0}")))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isBadRequest());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(route).with(principal).with(csrf)
                .contentType("application/json").content(body))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isBadRequest());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(route).with(principal).with(csrf)
                .header("Idempotency-Key",UUID.randomUUID()).contentType("application/json").content(body))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.itemVersion").value(linked.itemVersion()+1))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.entryId").value(entry.getId().toString()));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(route).with(principal).with(csrf)
                .header("Idempotency-Key",UUID.randomUUID()).contentType("application/json").content(body))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isConflict())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.code").value("STALE_VERSION"));
        // Permissão revogada na mesma sessão: 403.
        jdbc.update("DELETE FROM company_access_grant_permissions WHERE company_access_grant_id IN (SELECT id FROM company_access_grants WHERE company_id=? AND user_account_id=?) AND permission='FINANCIAL_ENTRY_MANAGE'",owner.getId(),actor.getId());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(route).with(principal).with(csrf)
                .header("Idempotency-Key",UUID.randomUUID()).contentType("application/json").content(body))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isForbidden());
    }

    void receipt(Company company,BankAccount bank,UUID command){jdbc.update("INSERT INTO financial_statement_import_receipts(company_id,actor_id,command_id,bank_account_id,fingerprint,result_state,committed_at) VALUES (?,?,?,?,?,?::text,now())",company.getId(),actor.getId(),command,bank.getId(),"a".repeat(64),"{}");}
    void fails(String sql,Object...args){assertThatThrownBy(()->new TransactionTemplate(transactions).execute(status->jdbc.update(sql,args))).isInstanceOf(DataIntegrityViolationException.class);}
    BankStatementItem save(Company company,BankAccount bank,StatementValues values){return statements.saveAndFlush(new BankStatementItem(company,bank,values,actor.getId()));}
    StatementValues value(String amount,String memo,String fit){return new StatementValues(LocalDate.of(2026,7,1),new BigDecimal(amount),memo,fit,"");}
    BankAccount bank(Company company,String name){return banks.saveAndFlush(new BankAccount(company,"Synthetic Statement "+name,BankAccountType.CASH,BigDecimal.ZERO,LocalDate.of(2026,1,1),true));}
    FinancialEntry entry(Company company,BankAccount bank){var date=LocalDate.of(2026,7,1);var category=categoryIds.computeIfAbsent(company.getId(),id->{var group=categories.saveAndFlush(FinancialCategory.group(company,FinancialDirection.EXPENSE,1,"Synthetic Statement Group"));return categories.saveAndFlush(FinancialCategory.subcategory(group,1,"Synthetic Statement Category")).getId();});return entries.saveAndFlush(new FinancialEntry(company,new FinancialEntryValues(FinancialDirection.EXPENSE,"Synthetic statement entry",BigDecimal.ONE,date,date,YearMonth.of(2026,7),date,null,null,bank.getId(),category,null,null,null,"","",""),actor.getId()));}
    Company company(String name,String cnpj){var firm=firms.saveAndFlush(new AccountingFirm("Synthetic Statement Firm "+name,true));firmIds.add(firm.getId());var client=clients.saveAndFlush(new Client(firm,"Synthetic Statement Client "+name,true));clientIds.add(client.getId());return companies.saveAndFlush(new Company(client,"Synthetic Statement Company "+name,cnpj));}
}
