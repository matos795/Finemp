package com.finemp.finance.reporting;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.finemp.TestcontainersConfiguration;
import com.finemp.access.*;
import com.finemp.accountingfirm.*;
import com.finemp.administration.OrganizationAccessDeniedException;
import com.finemp.client.*;
import com.finemp.company.*;
import com.finemp.finance.bank.*;
import com.finemp.finance.category.*;
import com.finemp.finance.entry.*;
import com.finemp.finance.reporting.MonthlyCashFlowStatementService.*;
import com.finemp.security.UserAccountPrincipal;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;

/** #664: demonstrativo do fluxo de caixa mensal, com regras F01/F02 e classificação efetiva. */
@SpringBootTest(properties={
        "finemp.finance.monthly-cash.enabled=true",
        "finemp.finance.catalog.enabled=true",
        "finemp.finance.entries.enabled=true"
})
@Import(TestcontainersConfiguration.class)
@AutoConfigureMockMvc
class MonthlyCashFlowStatementIntegrationTest {
    @Autowired MonthlyCashFlowStatementService statements;
    @Autowired CashTitlesReadService titles;
    @Autowired BankAccountRepository banks;
    @Autowired FinancialCategoryRepository categories;
    @Autowired FinancialEntryRepository entries;
    @Autowired CompanyRepository companies;
    @Autowired ClientRepository clients;
    @Autowired AccountingFirmRepository firms;
    @Autowired UserAccountRepository users;
    @Autowired CompanyAccessGrantRepository grants;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;

    Company owner,other;
    UserAccount allowed,entryOnly,bankOnly;
    UUID bankA,bankB,foreignBank,sales,rent,equipment,loans,foreignCategory;
    final List<UUID> firmIds=new ArrayList<>(),clientIds=new ArrayList<>(),userIds=new ArrayList<>();

    @BeforeEach
    void prepare() {
        owner=company("Owner","41414141000141");
        other=company("Other","42424242000142");
        allowed=user("Allowed");entryOnly=user("Entry only");bankOnly=user("Bank only");
        grant(allowed,Set.of(CompanyPermission.BANK_ACCOUNT_VIEW,CompanyPermission.FINANCIAL_ENTRY_VIEW));
        grant(entryOnly,Set.of(CompanyPermission.FINANCIAL_ENTRY_VIEW));
        grant(bankOnly,Set.of(CompanyPermission.BANK_ACCOUNT_VIEW));
        bankA=bank(owner,"Conta A","1000.00");
        bankB=bank(owner,"Conta B","-200.00");
        foreignBank=bank(other,"Conta estrangeira","999999.00");
        sales=category(owner,FinancialDirection.INCOME,"Vendas",CashActivity.OPERATING,null);
        rent=category(owner,FinancialDirection.EXPENSE,"Aluguel",CashActivity.OPERATING,CostBehavior.FIXED);
        equipment=category(owner,FinancialDirection.EXPENSE,"Equipamentos",CashActivity.INVESTING,null);
        loans=category(owner,FinancialDirection.INCOME,"Empréstimos",CashActivity.FINANCING,null);
        foreignCategory=category(other,FinancialDirection.INCOME,"Estrangeira",CashActivity.OPERATING,null);

        // Ano anterior: entra no saldo inicial, não nas colunas.
        entry(owner,bankA,sales,"300.00",null,LocalDate.of(2025,12,20),LocalDate.of(2025,12,20),null);
        // Janeiro: venda recebida com valor efetivo diferente do nominal.
        entry(owner,bankA,sales,"100.00","110.00",LocalDate.of(2026,1,10),LocalDate.of(2026,1,12),null);
        // Janeiro: aluguel pago; fevereiro: aluguel em aberto.
        entry(owner,bankB,rent,"40.00",null,LocalDate.of(2026,1,5),LocalDate.of(2026,1,5),null);
        entry(owner,bankB,rent,"40.00",null,LocalDate.of(2026,2,5),null,null);
        // Março: investimento pago marcado como variável no próprio lançamento.
        entry(owner,bankA,equipment,"25.50",null,LocalDate.of(2026,3,15),LocalDate.of(2026,3,15),CostBehavior.VARIABLE);
        // Abril: empréstimo em aberto.
        entry(owner,bankA,loans,"500.00",null,LocalDate.of(2026,4,1),null,null);
        // Pagamento futuro, fora do período consultado.
        entry(owner,bankA,sales,"7.00",null,LocalDate.of(2026,8,1),LocalDate.of(2026,8,1),null);
        // Outra empresa: nunca entra.
        entry(other,foreignBank,foreignCategory,"88888.00",null,LocalDate.of(2026,1,10),LocalDate.of(2026,1,10),null);
    }

    @AfterEach
    void clean() {
        for(var company:List.of(owner,other)) {
            jdbc.update("DELETE FROM financial_entries WHERE company_id=?",company.getId());
            jdbc.update("DELETE FROM operational_result_centers WHERE company_id=? AND parent_id IS NOT NULL",company.getId());
            jdbc.update("DELETE FROM operational_result_centers WHERE company_id=?",company.getId());
            jdbc.update("DELETE FROM financial_categories WHERE company_id=? AND parent_id IS NOT NULL",company.getId());
            jdbc.update("DELETE FROM financial_categories WHERE company_id=?",company.getId());
            jdbc.update("DELETE FROM financial_bank_accounts WHERE company_id=?",company.getId());
            jdbc.update("DELETE FROM company_access_grant_permissions WHERE company_access_grant_id IN (SELECT id FROM company_access_grants WHERE company_id=?)",company.getId());
            jdbc.update("DELETE FROM company_access_grants WHERE company_id=?",company.getId());
            jdbc.update("DELETE FROM companies WHERE id=?",company.getId());
        }
        for(var id:clientIds)jdbc.update("DELETE FROM clients WHERE id=?",id);
        for(var id:firmIds)jdbc.update("DELETE FROM accounting_firms WHERE id=?",id);
        for(var id:userIds)jdbc.update("DELETE FROM user_accounts WHERE id=?",id);
    }

    @Test
    void realizedMonthlyColumnsCarryNetsTotalsAveragesAndBalances() {
        var report=statements.report(allowed.getId(),owner.getId(),2026,1,4,Mode.REALIZED,View.MONTH);

        assertThat(report.columns()).extracting(Column::firstMonth).containsExactly(1,2,3,4);
        var operating=activity(report,CashActivity.OPERATING);
        assertValues(operating.income(),"110.00","0.00","0.00","0.00");
        assertThat(operating.income().total()).isEqualByComparingTo("110.00");
        assertThat(operating.income().average()).isEqualByComparingTo("27.50");
        assertValues(operating.expense(),"40.00","0.00","0.00","0.00");
        assertValues(operating.net(),"70.00","0.00","0.00","0.00");
        assertValues(activity(report,CashActivity.INVESTING).net(),"0.00","0.00","-25.50","0.00");
        assertValues(activity(report,CashActivity.FINANCING).net(),"0.00","0.00","0.00","0.00");
        assertValues(report.freeCashFlow(),"70.00","0.00","-25.50","0.00");
        assertThat(report.freeCashFlow().total()).isEqualByComparingTo("44.50");
        assertThat(report.freeCashFlow().average()).isEqualByComparingTo("11.13");
        assertValues(report.variation(),"70.00","0.00","-25.50","0.00");

        // F01: contas (1000,00 − 200,00) + recebido no ano anterior (300,00).
        assertThat(report.balanceUnavailableReason()).isNull();
        assertValues(report.openingBalance(),"1100.00","1170.00","1170.00","1144.50");
        assertValues(report.closingBalance(),"1170.00","1170.00","1144.50","1144.50");
        assertThat(report.openingBalance().total()).isEqualByComparingTo("1100.00");
        assertThat(report.closingBalance().total()).isEqualByComparingTo("1144.50");
        assertThat(report.openingBalance().average()).isNull();
    }

    @Test
    void costBehaviorUsesEntryOverrideThenCategoryThenDirectionDefault() {
        var report=statements.report(allowed.getId(),owner.getId(),2026,1,4,Mode.REALIZED,View.MONTH);

        var operating=activity(report,CashActivity.OPERATING);
        // Receita sem classificação: variável pelo padrão homologado.
        assertThat(operating.incomeVariable().total()).isEqualByComparingTo("110.00");
        assertThat(operating.incomeFixed().total()).isEqualByComparingTo("0.00");
        assertThat(operating.expenseFixed().total()).isEqualByComparingTo("40.00");
        var investing=activity(report,CashActivity.INVESTING);
        // Override no lançamento prevalece sobre o padrão de despesa (fixo).
        assertThat(investing.expenseVariable().total()).isEqualByComparingTo("25.50");
        assertThat(investing.expenseFixed().total()).isEqualByComparingTo("0.00");
    }

    @Test
    void allModeAddsOpenTitlesByDueDateAndHasNoBalance() {
        var report=statements.report(allowed.getId(),owner.getId(),2026,1,4,Mode.ALL,View.MONTH);

        assertValues(activity(report,CashActivity.OPERATING).expense(),"40.00","40.00","0.00","0.00");
        assertValues(activity(report,CashActivity.FINANCING).income(),"0.00","0.00","0.00","500.00");
        assertThat(report.openingBalance()).isNull();
        assertThat(report.closingBalance()).isNull();
        assertThat(report.balanceUnavailableReason()).isEqualTo(BalanceUnavailableReason.MODE);

        var open=statements.report(allowed.getId(),owner.getId(),2026,1,4,Mode.OPEN,View.MONTH);
        assertValues(activity(open,CashActivity.OPERATING).income(),"0.00","0.00","0.00","0.00");
        assertValues(activity(open,CashActivity.OPERATING).expense(),"0.00","40.00","0.00","0.00");
    }

    @Test
    void quarterColumnsAreCivilQuartersClippedToThePeriodAndYearIsOneColumn() {
        var quarters=statements.report(allowed.getId(),owner.getId(),2026,2,7,Mode.REALIZED,View.QUARTER);
        assertThat(quarters.columns()).extracting(c->c.firstMonth()+"-"+c.lastMonth()).containsExactly("2-3","4-6","7-7");
        assertValues(activity(quarters,CashActivity.INVESTING).expense(),"25.50","0.00","0.00");
        // Média continua mensal: total do período ÷ 6 meses.
        assertThat(activity(quarters,CashActivity.INVESTING).expense().average()).isEqualByComparingTo("4.25");
        assertValues(quarters.openingBalance(),"1170.00","1144.50","1144.50");

        var year=statements.report(allowed.getId(),owner.getId(),2026,1,12,Mode.REALIZED,View.YEAR);
        assertThat(year.columns()).extracting(c->c.firstMonth()+"-"+c.lastMonth()).containsExactly("1-12");
        assertValues(activity(year,CashActivity.OPERATING).income(),"117.00");
        assertValues(year.closingBalance(),"1151.50");
    }

    @Test
    void balancesNeedBankPermissionAndTheReportNeedsEntryPermission() {
        var withoutBank=statements.report(entryOnly.getId(),owner.getId(),2026,1,4,Mode.REALIZED,View.MONTH);
        assertThat(withoutBank.openingBalance()).isNull();
        assertThat(withoutBank.balanceUnavailableReason()).isEqualTo(BalanceUnavailableReason.PERMISSION);
        assertThat(activity(withoutBank,CashActivity.OPERATING).income().total()).isEqualByComparingTo("110.00");

        assertThatThrownBy(()->statements.report(bankOnly.getId(),owner.getId(),2026,1,4,Mode.REALIZED,View.MONTH))
                .isInstanceOf(OrganizationAccessDeniedException.class);
        assertThatThrownBy(()->statements.report(allowed.getId(),other.getId(),2026,1,4,Mode.REALIZED,View.MONTH))
                .isInstanceOf(OrganizationAccessDeniedException.class);
    }

    @Test
    void resultCenterFilterKeepsTheSubtreeHasNoBalanceAndAppliesToTheCategoryDrillDown() throws Exception {
        var root=center(owner,null,"1","GROUP");var child=center(owner,root,"1.1","ANALYTICAL");var sibling=center(owner,null,"10","ANALYTICAL");
        var foreign=center(other,null,"1","ANALYTICAL");
        jdbc.update("UPDATE financial_entries SET result_center_id=? WHERE company_id=? AND nominal_amount=100.00",child,owner.getId());
        jdbc.update("UPDATE financial_entries SET result_center_id=? WHERE company_id=? AND nominal_amount=40.00 AND due_date=DATE '2026-01-05'",sibling,owner.getId());

        var byRoot=statements.report(allowed.getId(),owner.getId(),2026,1,4,Mode.REALIZED,View.MONTH,root);
        assertValues(activity(byRoot,CashActivity.OPERATING).income(),"110.00","0.00","0.00","0.00");
        assertValues(activity(byRoot,CashActivity.OPERATING).expense(),"0.00","0.00","0.00","0.00");
        assertValues(activity(byRoot,CashActivity.INVESTING).expense(),"0.00","0.00","0.00","0.00");
        // Contas bancárias não pertencem a centro: sem saldo, com o motivo.
        assertThat(byRoot.openingBalance()).isNull();
        assertThat(byRoot.balanceUnavailableReason()).isEqualTo(BalanceUnavailableReason.CENTER);
        var bySibling=statements.report(allowed.getId(),owner.getId(),2026,1,4,Mode.REALIZED,View.MONTH,sibling);
        assertValues(activity(bySibling,CashActivity.OPERATING).expense(),"40.00","0.00","0.00","0.00");
        assertValues(activity(bySibling,CashActivity.OPERATING).income(),"0.00","0.00","0.00","0.00");

        var categories=titles.byCategory(allowed.getId(),owner.getId(),"2026-01",FinancialDirection.INCOME,CashTitlesReadService.State.REALIZED,null,root,0,20);
        assertThat(categories.items()).hasSize(1);
        assertThat(categories.items().getFirst().amount()).isEqualByComparingTo("110.00");
        assertThat(titles.list(allowed.getId(),owner.getId(),"2026-01",FinancialDirection.EXPENSE,CashTitlesReadService.State.REALIZED,null,null,root,0,20).totalItems()).isZero();

        assertThatThrownBy(()->statements.report(allowed.getId(),owner.getId(),2026,1,4,Mode.REALIZED,View.MONTH,foreign))
                .isInstanceOf(com.finemp.administration.SaasResourceNotFoundException.class);
        mvc.perform(get("/api/companies/"+owner.getId()+"/financial-reports/monthly-cash-flow").param("year","2026").param("resultCenterId",foreign.toString()).with(as(allowed)))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/companies/"+owner.getId()+"/financial-reports/monthly-cash-flow").param("year","2026").param("fromMonth","1").param("toMonth","4").param("resultCenterId",root.toString()).with(as(allowed)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.balanceUnavailableReason").value("CENTER"))
                .andExpect(jsonPath("$.activities[0].income.values[0]").value("110.00"));
        mvc.perform(get("/api/companies/"+owner.getId()+"/financial-reports/monthly-cash-totals/by-category").param("month","2026-01").param("direction","INCOME").param("state","REALIZED").param("resultCenterId",foreign.toString()).with(as(allowed)))
                .andExpect(status().isNotFound());
    }

    private UUID center(Company company,UUID parent,String code,String type) {
        var id=UUID.randomUUID();
        jdbc.update("INSERT INTO operational_result_centers(id,company_id,parent_id,code,name,search_name,sort_key,active,version,type) VALUES(?,?,?,?,?,?,?,true,0,?)",
                id,company.getId(),parent,code,"Synthetic center "+code,"synthetic center "+code,code.replace(".","/"),type);
        return id;
    }

    @Test
    void invalidPeriodsAreRejected() {
        assertThatThrownBy(()->statements.report(allowed.getId(),owner.getId(),2026,5,4,Mode.REALIZED,View.MONTH)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->statements.report(allowed.getId(),owner.getId(),2026,0,4,Mode.REALIZED,View.MONTH)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->statements.report(allowed.getId(),owner.getId(),2026,1,13,Mode.REALIZED,View.MONTH)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->statements.report(allowed.getId(),owner.getId(),0,1,12,Mode.REALIZED,View.MONTH)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void httpRouteReturnsExactTextAndMapsErrors() throws Exception {
        var route="/api/companies/"+owner.getId()+"/financial-reports/monthly-cash-flow";
        mvc.perform(get(route).param("year","2026").param("fromMonth","1").param("toMonth","4").with(as(allowed)))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control",org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(jsonPath("$.mode").value("REALIZED"))
                .andExpect(jsonPath("$.view").value("MONTH"))
                .andExpect(jsonPath("$.columns[0].firstMonth").value(1))
                .andExpect(jsonPath("$.activities[0].activity").value("OPERATING"))
                .andExpect(jsonPath("$.activities[0].income.values[0]").value("110.00"))
                .andExpect(jsonPath("$.activities[0].income.average").value("27.50"))
                .andExpect(jsonPath("$.openingBalance.total").value("1100.00"));
        mvc.perform(get(route).param("year","2026").param("fromMonth","6").param("toMonth","2").with(as(allowed)))
                .andExpect(status().isBadRequest());
        mvc.perform(get(route).param("year","2026").param("mode","SOMETHING").with(as(allowed)))
                .andExpect(status().isBadRequest());
        mvc.perform(get(route).param("year","2026").with(as(bankOnly)))
                .andExpect(status().isForbidden());
    }

    private static org.springframework.test.web.servlet.request.RequestPostProcessor as(UserAccount user) {
        return authentication(new UsernamePasswordAuthenticationToken(new UserAccountPrincipal(user),null,List.of()));
    }

    private static ActivityRows activity(Report report,CashActivity activity) {
        return report.activities().stream().filter(row->row.activity()==activity).findFirst().orElseThrow();
    }

    private static void assertValues(Row row,String... expected) {
        assertThat(row.values()).hasSize(expected.length);
        for(int i=0;i<expected.length;i++)assertThat(row.values().get(i)).as("coluna "+i).isEqualByComparingTo(expected[i]);
    }

    private void entry(Company company,UUID bank,UUID category,String nominal,String actual,LocalDate due,LocalDate paid,CostBehavior override) {
        var values=new FinancialEntryValues(
                FinancialDirection.valueOf(jdbc.queryForObject("SELECT direction FROM financial_categories WHERE id=?",String.class,category)),
                "Synthetic monthly flow entry",new BigDecimal(nominal),due,due,YearMonth.from(due),due,paid,
                actual==null?null:new BigDecimal(actual),bank,category,null,null,override,"","SYNTHETIC","");
        entries.saveAndFlush(new FinancialEntry(company,values,allowed.getId()));
    }

    private UUID bank(Company company,String name,String opening) {
        return banks.saveAndFlush(new BankAccount(company,name,BankAccountType.CURRENT,new BigDecimal(opening),LocalDate.of(2026,1,1),true)).getId();
    }

    private UUID category(Company company,FinancialDirection direction,String label,CashActivity activity,CostBehavior cost) {
        var group=FinancialCategory.group(company,direction,categories.count()+1,"Synthetic "+label);
        group.updateGroup("Synthetic "+label,activity,direction==FinancialDirection.INCOME?OperationalDreLine.REC:OperationalDreLine.DADM,cost);
        group=categories.saveAndFlush(group);
        return categories.saveAndFlush(FinancialCategory.subcategory(group,1,"Synthetic child "+label)).getId();
    }

    private Company company(String label,String cnpj) {
        var firm=firms.saveAndFlush(new AccountingFirm("Synthetic Flow Firm "+label,true));
        firmIds.add(firm.getId());
        var client=clients.saveAndFlush(new Client(firm,"Synthetic Flow Client "+label,true));
        clientIds.add(client.getId());
        return companies.saveAndFlush(new Company(client,"Synthetic Flow Company "+label,cnpj));
    }

    private UserAccount user(String label) {
        var user=users.saveAndFlush(new UserAccount("Synthetic Flow "+label,UUID.randomUUID()+"@example.invalid","hash"));
        userIds.add(user.getId());
        return user;
    }

    private void grant(UserAccount user,Set<CompanyPermission> permissions) {
        grants.saveAndFlush(new CompanyAccessGrant(user,owner,CompanyAccessRole.CUSTOM,CostCenterScope.ALL,permissions));
    }
}
