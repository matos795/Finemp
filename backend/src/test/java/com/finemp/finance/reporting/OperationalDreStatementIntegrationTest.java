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
import com.finemp.finance.reporting.OperationalDreStatementService.*;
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

/** #666: DRE operacional do período com F06/F07, margens, AV%, visões e abertura por categoria. */
@SpringBootTest(properties={
        "finemp.finance.operational-dre.enabled=true",
        "finemp.finance.catalog.enabled=true",
        "finemp.finance.entries.enabled=true"
})
@Import(TestcontainersConfiguration.class)
@AutoConfigureMockMvc
class OperationalDreStatementIntegrationTest {
    @Autowired OperationalDreStatementService statements;
    @Autowired OperationalDreEffectReadService effects;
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
    UserAccount allowed,outsider;
    UUID bank,foreignBank,salesA,salesB,costs,admin,outside,foreignSales;
    final List<UUID> firmIds=new ArrayList<>(),clientIds=new ArrayList<>(),userIds=new ArrayList<>();

    @BeforeEach
    void prepare() {
        owner=company("Owner","43434343000143");
        other=company("Other","44444444000144");
        allowed=user("Allowed");outsider=user("Outsider");
        grants.saveAndFlush(new CompanyAccessGrant(allowed,owner,CompanyAccessRole.CUSTOM,CostCenterScope.ALL,Set.of(CompanyPermission.FINANCIAL_ENTRY_VIEW)));
        grants.saveAndFlush(new CompanyAccessGrant(outsider,owner,CompanyAccessRole.CUSTOM,CostCenterScope.ALL,Set.of(CompanyPermission.BANK_ACCOUNT_VIEW)));
        bank=bank(owner);foreignBank=bank(other);
        var revenue=group(owner,FinancialDirection.INCOME,"Receitas",OperationalDreLine.REC);
        salesA=sub(revenue,1,"Vendas A");salesB=sub(revenue,2,"Vendas B");
        costs=sub(group(owner,FinancialDirection.EXPENSE,"Custos",OperationalDreLine.CUS),1,"Mercadorias");
        admin=sub(group(owner,FinancialDirection.EXPENSE,"Administrativas",OperationalDreLine.DADM),1,"Aluguel");
        outside=sub(group(owner,FinancialDirection.EXPENSE,"Fora da DRE",OperationalDreLine.NAO),1,"Retiradas");
        foreignSales=sub(group(other,FinancialDirection.INCOME,"Estrangeira",OperationalDreLine.REC),1,"Vendas");

        // Jan: venda de 1.000,00 recebida em fevereiro por 990,00 (diferença −10,00 em DFIN, fev).
        entry(owner,salesA,"1000.00",YearMonth.of(2026,1),LocalDate.of(2026,2,1),"990.00");
        entry(owner,costs,"300.00",YearMonth.of(2026,1),null,null);
        // Fev: aluguel de 100,00 pago por 105,00 (diferença −5,00 em DFIN, fev).
        entry(owner,admin,"100.00",YearMonth.of(2026,2),LocalDate.of(2026,2,10),"105.00");
        // Mar: NAO não entra.
        entry(owner,outside,"999.00",YearMonth.of(2026,3),null,null);
        entry(owner,salesB,"500.00",YearMonth.of(2026,4),null,null);
        entry(other,foreignSales,"77777.00",YearMonth.of(2026,1),null,null);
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
    void linesSubtotalsTotalsAveragesAndVerticalAnalysis() {
        var report=statements.report(allowed.getId(),owner.getId(),2026,1,4,View.MONTH);

        assertThat(report.partial()).isTrue();
        assertThat(report.coverage()).containsExactly("FINANCIAL_ENTRIES");
        assertValues(line(report,OperationalDreLine.REC).row(),"1000.00","0.00","0.00","500.00");
        assertThat(line(report,OperationalDreLine.REC).row().total()).isEqualByComparingTo("1500.00");
        assertThat(line(report,OperationalDreLine.REC).row().average()).isEqualByComparingTo("375.00");
        assertThat(line(report,OperationalDreLine.REC).row().verticalPercent()).isEqualByComparingTo("100.0");
        assertValues(line(report,OperationalDreLine.CUS).row(),"-300.00","0.00","0.00","0.00");
        assertThat(line(report,OperationalDreLine.CUS).row().verticalPercent()).isEqualByComparingTo("-20.0");
        assertValues(line(report,OperationalDreLine.DADM).row(),"0.00","-100.00","0.00","0.00");
        assertValues(line(report,OperationalDreLine.DFIN).row(),"0.00","-15.00","0.00","0.00");
        assertThat(report.lines()).noneMatch(l->l.line()==OperationalDreLine.NAO);

        assertValues(report.subtotals().netRevenue(),"1000.00","0.00","0.00","500.00");
        assertValues(report.subtotals().grossProfit(),"700.00","0.00","0.00","500.00");
        assertValues(report.subtotals().ebitda(),"700.00","-100.00","0.00","500.00");
        assertValues(report.subtotals().netResult(),"700.00","-115.00","0.00","500.00");
        assertThat(report.subtotals().netResult().total()).isEqualByComparingTo("1085.00");
        assertValues(report.operatingExpenses(),"0.00","-100.00","0.00","0.00");
        assertValues(report.financialResult(),"0.00","-15.00","0.00","0.00");
    }

    @Test
    void marginsUseNetRevenueWithOneDecimalAndNullOnZeroBase() {
        var report=statements.report(allowed.getId(),owner.getId(),2026,1,4,View.MONTH);

        assertThat(report.margins().gross().values()).containsExactly(new BigDecimal("70.0"),null,null,new BigDecimal("100.0"));
        assertThat(report.margins().gross().total()).isEqualByComparingTo("80.0");
        assertThat(report.margins().net().total()).isEqualByComparingTo("72.3");
        assertThat(report.margins().ebitda().total()).isEqualByComparingTo("73.3");

        var empty=statements.report(allowed.getId(),owner.getId(),2026,5,6,View.MONTH);
        assertThat(empty.margins().net().total()).isNull();
        assertThat(line(empty,OperationalDreLine.REC).row().verticalPercent()).isNull();
    }

    @Test
    void eachLineOpensByCategoryWithTheSameEffects() {
        var report=statements.report(allowed.getId(),owner.getId(),2026,1,4,View.MONTH);

        var rec=line(report,OperationalDreLine.REC).categories();
        assertThat(rec).extracting(CategoryRow::categoryId).containsExactly(salesA,salesB);
        assertThat(rec.get(0).name()).isEqualTo("Synthetic Vendas A");
        assertThat(rec.get(0).code()).isNotBlank();
        assertValues(rec.get(0).row(),"1000.00","0.00","0.00","0.00");
        assertValues(rec.get(1).row(),"0.00","0.00","0.00","500.00");
        // Diferenças de baixa ficam na categoria de origem, dentro de DFIN.
        var dfin=line(report,OperationalDreLine.DFIN).categories();
        assertThat(dfin).extracting(CategoryRow::categoryId).containsExactlyInAnyOrder(salesA,admin);
    }

    @Test
    void quarterAndYearViewsAggregateTheSameMonths() {
        var quarters=statements.report(allowed.getId(),owner.getId(),2026,1,4,View.QUARTER);
        assertThat(quarters.columns()).extracting(c->c.firstMonth()+"-"+c.lastMonth()).containsExactly("1-3","4-4");
        assertValues(line(quarters,OperationalDreLine.REC).row(),"1000.00","500.00");
        assertThat(quarters.margins().net().values()).containsExactly(new BigDecimal("58.5"),new BigDecimal("100.0"));

        var year=statements.report(allowed.getId(),owner.getId(),2026,1,12,View.YEAR);
        assertValues(year.subtotals().netResult(),"1085.00");
        assertThat(year.subtotals().netResult().average()).isEqualByComparingTo("90.42");
    }

    @Test
    void resultCenterFilterAppliesToTheStatementAndTheEffects() throws Exception {
        var root=center(owner,null,"1","GROUP");var child=center(owner,root,"1.1","ANALYTICAL");var sibling=center(owner,null,"10","ANALYTICAL");
        var foreign=center(other,null,"1","ANALYTICAL");
        jdbc.update("UPDATE financial_entries SET result_center_id=? WHERE company_id=? AND nominal_amount=1000.00",child,owner.getId());
        jdbc.update("UPDATE financial_entries SET result_center_id=? WHERE company_id=? AND nominal_amount=100.00",sibling,owner.getId());

        var byRoot=statements.report(allowed.getId(),owner.getId(),2026,1,4,View.MONTH,root);
        assertValues(line(byRoot,OperationalDreLine.REC).row(),"1000.00","0.00","0.00","0.00");
        assertValues(line(byRoot,OperationalDreLine.DADM).row(),"0.00","0.00","0.00","0.00");
        assertValues(line(byRoot,OperationalDreLine.DFIN).row(),"0.00","-10.00","0.00","0.00");
        assertValues(line(byRoot,OperationalDreLine.CUS).row(),"0.00","0.00","0.00","0.00");
        var bySibling=statements.report(allowed.getId(),owner.getId(),2026,1,4,View.MONTH,sibling);
        assertValues(line(bySibling,OperationalDreLine.DFIN).row(),"0.00","-5.00","0.00","0.00");

        var february=effects.list(allowed.getId(),owner.getId(),"2026-02",OperationalDreLine.DFIN,root,0,20);
        assertThat(february.items()).hasSize(1);
        assertThat(february.items().getFirst().amount()).isEqualByComparingTo("-10.00");

        assertThatThrownBy(()->statements.report(allowed.getId(),owner.getId(),2026,1,4,View.MONTH,foreign))
                .isInstanceOf(com.finemp.administration.SaasResourceNotFoundException.class);
        var route="/api/companies/"+owner.getId()+"/financial-reports/operational-dre";
        mvc.perform(get(route+"/statement").param("year","2026").param("resultCenterId",foreign.toString()).with(as(allowed)))
                .andExpect(status().isNotFound());
        mvc.perform(get(route+"/effects").param("month","2026-02").param("resultCenterId",root.toString()).with(as(allowed)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(1));
    }

    private UUID center(Company company,UUID parent,String code,String type) {
        var id=UUID.randomUUID();
        jdbc.update("INSERT INTO operational_result_centers(id,company_id,parent_id,code,name,search_name,sort_key,active,version,type) VALUES(?,?,?,?,?,?,?,true,0,?)",
                id,company.getId(),parent,code,"Synthetic center "+code,"synthetic center "+code,code.replace(".","/"),type);
        return id;
    }

    @Test
    void permissionsCompanyIsolationAndValidation() {
        assertThatThrownBy(()->statements.report(outsider.getId(),owner.getId(),2026,1,12,View.MONTH)).isInstanceOf(OrganizationAccessDeniedException.class);
        assertThatThrownBy(()->statements.report(allowed.getId(),other.getId(),2026,1,12,View.MONTH)).isInstanceOf(OrganizationAccessDeniedException.class);
        assertThatThrownBy(()->statements.report(allowed.getId(),owner.getId(),2026,4,3,View.MONTH)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->statements.report(allowed.getId(),owner.getId(),2026,0,3,View.MONTH)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void httpRouteReturnsExactTextAndMapsErrors() throws Exception {
        var route="/api/companies/"+owner.getId()+"/financial-reports/operational-dre/statement";
        mvc.perform(get(route).param("year","2026").param("fromMonth","1").param("toMonth","4").with(as(allowed)))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control",org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(jsonPath("$.lines[0].line").value("REC"))
                .andExpect(jsonPath("$.lines[0].row.values[0]").value("1000.00"))
                .andExpect(jsonPath("$.lines[0].row.verticalPercent").value("100.0"))
                .andExpect(jsonPath("$.margins.gross.values[1]").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.subtotals.netResult.total").value("1085.00"));
        mvc.perform(get(route).param("year","2026").param("fromMonth","5").param("toMonth","1").with(as(allowed)))
                .andExpect(status().isBadRequest());
        mvc.perform(get(route).param("year","2026").with(as(outsider)))
                .andExpect(status().isForbidden());
    }

    private static org.springframework.test.web.servlet.request.RequestPostProcessor as(UserAccount user) {
        return authentication(new UsernamePasswordAuthenticationToken(new UserAccountPrincipal(user),null,List.of()));
    }

    private static LineRows line(Report report,OperationalDreLine line) {
        return report.lines().stream().filter(row->row.line()==line).findFirst().orElseThrow();
    }

    private static void assertValues(Row row,String... expected) {
        assertThat(row.values()).hasSize(expected.length);
        for(int i=0;i<expected.length;i++)assertThat(row.values().get(i)).as("coluna "+i).isEqualByComparingTo(expected[i]);
    }

    private void entry(Company company,UUID category,String nominal,YearMonth competence,LocalDate paid,String actual) {
        var direction=FinancialDirection.valueOf(jdbc.queryForObject("SELECT direction FROM financial_categories WHERE id=?",String.class,category));
        var date=competence.atDay(5);
        var values=new FinancialEntryValues(direction,"Synthetic DRE entry",new BigDecimal(nominal),date,date,competence,date,paid,
                actual==null?null:new BigDecimal(actual),company==owner?bank:foreignBank,category,null,null,null,"","SYNTHETIC","");
        entries.saveAndFlush(new FinancialEntry(company,values,allowed.getId()));
    }

    private UUID bank(Company company) {
        return banks.saveAndFlush(new BankAccount(company,"Conta",BankAccountType.CURRENT,BigDecimal.ZERO,LocalDate.of(2026,1,1),true)).getId();
    }

    private FinancialCategory group(Company company,FinancialDirection direction,String label,OperationalDreLine line) {
        var group=FinancialCategory.group(company,direction,categories.count()+1,"Synthetic "+label);
        group.updateGroup("Synthetic "+label,CashActivity.OPERATING,line,null);
        return categories.saveAndFlush(group);
    }

    private UUID sub(FinancialCategory group,long sequence,String label) {
        return categories.saveAndFlush(FinancialCategory.subcategory(group,sequence,"Synthetic "+label)).getId();
    }

    private Company company(String label,String cnpj) {
        var firm=firms.saveAndFlush(new AccountingFirm("Synthetic DRE Firm "+label,true));
        firmIds.add(firm.getId());
        var client=clients.saveAndFlush(new Client(firm,"Synthetic DRE Client "+label,true));
        clientIds.add(client.getId());
        return companies.saveAndFlush(new Company(client,"Synthetic DRE Company "+label,cnpj));
    }

    private UserAccount user(String label) {
        var user=users.saveAndFlush(new UserAccount("Synthetic DRE "+label,UUID.randomUUID()+"@example.invalid","hash"));
        userIds.add(user.getId());
        return user;
    }
}
