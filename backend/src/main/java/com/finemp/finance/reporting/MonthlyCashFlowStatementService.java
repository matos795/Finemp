package com.finemp.finance.reporting;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.finemp.access.CompanyPermission;
import com.finemp.access.CompanyPermissionAuthorizationService;
import com.finemp.administration.OrganizationAccessDeniedException;
import com.finemp.finance.category.CashActivity;
import com.finemp.finance.category.CostBehavior;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Demonstrativo do fluxo de caixa mensal (#664): a tabela "Fluxo mensal" pronta
 * para exibição, com líquidos, saldos, total e média calculados aqui, nunca no
 * navegador.
 *
 * <p>Regras homologadas: realizado pela data de pagamento com valor efetivo e
 * em aberto pelo vencimento (F02); saldo = saldo inicial das contas + entradas
 * efetivas − saídas efetivas até a data (F01; transferências entre contas da
 * empresa se anulam no total); atividade e fixo/variável com o mesmo fallback
 * da leitura de lançamentos.
 */
@Service
@ConditionalOnProperty(prefix="finemp.finance.monthly-cash",name="enabled",havingValue="true")
@Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ,timeout=5)
public class MonthlyCashFlowStatementService {
    public enum Mode { REALIZED, OPEN, ALL }
    public enum View { MONTH, QUARTER, YEAR }
    /** Por que as linhas de saldo não vêm: modo sem saldo homologado ou falta de acesso a contas. */
    public enum BalanceUnavailableReason { MODE, PERMISSION, CENTER }

    private static final int SCALE=2;

    private final CompanyPermissionAuthorizationService permissions;
    private final NamedParameterJdbcTemplate jdbc;
    private final ResultCenterSubtreeFilter centers;

    public MonthlyCashFlowStatementService(CompanyPermissionAuthorizationService permissions,NamedParameterJdbcTemplate jdbc,ResultCenterSubtreeFilter centers) {
        this.permissions=permissions;
        this.jdbc=jdbc;
        this.centers=centers;
    }

    public Report report(UUID actor,UUID company,int year,int fromMonth,int toMonth,Mode mode,View view) {
        return report(actor,company,year,fromMonth,toMonth,mode,view,null);
    }

    /**
     * Com centro (#674): só lançamentos do centro e dos subcentros. Contas bancárias
     * não pertencem a centro, então não há saldo por centro (motivo CENTER).
     */
    public Report report(UUID actor,UUID company,int year,int fromMonth,int toMonth,Mode mode,View view,UUID resultCenterId) {
        if(actor==null || company==null || !can(actor,company,CompanyPermission.FINANCIAL_ENTRY_VIEW,CompanyPermission.FINANCIAL_ENTRY_MANAGE))
            throw new OrganizationAccessDeniedException();
        if(year<1 || year>9999 || fromMonth<1 || toMonth>12 || fromMonth>toMonth || mode==null || view==null)
            throw new IllegalArgumentException("Período do fluxo de caixa inválido.");

        var flows=monthlyFlows(company,year,resultCenterId);
        var columns=columns(fromMonth,toMonth,view);
        int monthCount=toMonth-fromMonth+1;

        var activities=new ArrayList<ActivityRows>(3);
        for(var activity:CashActivity.values()) {
            var income=row(columns,monthCount,m->flows.amount(m,activity,true,null,mode));
            var expense=row(columns,monthCount,m->flows.amount(m,activity,false,null,mode));
            activities.add(new ActivityRows(activity,income,expense,
                    row(columns,monthCount,m->flows.amount(m,activity,true,null,mode).subtract(flows.amount(m,activity,false,null,mode))),
                    row(columns,monthCount,m->flows.amount(m,activity,true,CostBehavior.FIXED,mode)),
                    row(columns,monthCount,m->flows.amount(m,activity,true,CostBehavior.VARIABLE,mode)),
                    row(columns,monthCount,m->flows.amount(m,activity,false,CostBehavior.FIXED,mode)),
                    row(columns,monthCount,m->flows.amount(m,activity,false,CostBehavior.VARIABLE,mode))));
        }
        var freeCashFlow=row(columns,monthCount,m->flows.net(m,CashActivity.OPERATING,mode).add(flows.net(m,CashActivity.INVESTING,mode)));
        var variation=row(columns,monthCount,m->flows.net(m,null,mode));

        BalanceUnavailableReason reason=null;
        Row opening=null,closing=null;
        if(resultCenterId!=null)reason=BalanceUnavailableReason.CENTER;
        else if(mode!=Mode.REALIZED)reason=BalanceUnavailableReason.MODE;
        else if(!can(actor,company,CompanyPermission.BANK_ACCOUNT_VIEW,CompanyPermission.BANK_ACCOUNT_MANAGE))reason=BalanceUnavailableReason.PERMISSION;
        else {
            var balanceBeforeYear=balanceBefore(company,LocalDate.of(year,1,1));
            var openingValues=new ArrayList<BigDecimal>(columns.size());
            var closingValues=new ArrayList<BigDecimal>(columns.size());
            for(var column:columns) {
                var before=balanceBeforeYear.add(realizedNetBetween(flows,1,column.firstMonth()-1));
                openingValues.add(before);
                closingValues.add(before.add(realizedNetBetween(flows,column.firstMonth(),column.lastMonth())));
            }
            opening=new Row(openingValues,openingValues.getFirst(),null);
            closing=new Row(closingValues,closingValues.getLast(),null);
        }
        return new Report(year,fromMonth,toMonth,mode,view,columns,activities,freeCashFlow,variation,opening,closing,reason);
    }

    private boolean can(UUID actor,UUID company,CompanyPermission view,CompanyPermission manage) {
        return permissions.hasFreshPermission(actor,company,view) || permissions.hasFreshPermission(actor,company,manage);
    }

    private static BigDecimal realizedNetBetween(Flows flows,int first,int last) {
        var total=zero();
        for(int m=first;m<=last;m++)total=total.add(flows.net(m,null,Mode.REALIZED));
        return total;
    }

    private static List<Column> columns(int fromMonth,int toMonth,View view) {
        var columns=new ArrayList<Column>();
        switch(view) {
            case MONTH -> { for(int m=fromMonth;m<=toMonth;m++)columns.add(new Column(m,m)); }
            case YEAR -> columns.add(new Column(fromMonth,toMonth));
            case QUARTER -> {
                int m=fromMonth;
                while(m<=toMonth) {
                    int quarterEnd=((m-1)/3+1)*3;
                    int last=Math.min(quarterEnd,toMonth);
                    columns.add(new Column(m,last));
                    m=last+1;
                }
            }
        }
        return List.copyOf(columns);
    }

    private static Row row(List<Column> columns,int monthCount,java.util.function.IntFunction<BigDecimal> monthValue) {
        var values=new ArrayList<BigDecimal>(columns.size());
        var total=zero();
        for(var column:columns) {
            var value=zero();
            for(int m=column.firstMonth();m<=column.lastMonth();m++)value=value.add(monthValue.apply(m));
            values.add(value);
            total=total.add(value);
        }
        return new Row(values,total,total.divide(BigDecimal.valueOf(monthCount),SCALE,RoundingMode.HALF_UP));
    }

    private Flows monthlyFlows(UUID company,int year,UUID resultCenterId) {
        var params=new MapSqlParameterSource()
                .addValue("company",company)
                .addValue("from",LocalDate.of(year,1,1))
                .addValue("to",LocalDate.of(year,12,31));
        String sql="""
            SELECT EXTRACT(MONTH FROM COALESCE(e.payment_date,e.due_date))::int AS month,
                COALESCE(c.cash_activity,p.cash_activity,'OPERATING') AS activity,
                COALESCE(e.cost_behavior_override,c.cost_behavior,p.cost_behavior,
                    CASE WHEN e.direction='INCOME' THEN 'VARIABLE' ELSE 'FIXED' END) AS cost,
                e.direction,
                e.payment_date IS NOT NULL AS realized,
                sum(CASE WHEN e.payment_date IS NOT NULL THEN COALESCE(e.actual_paid_amount,e.nominal_amount) ELSE e.nominal_amount END) AS amount
            FROM financial_entries e
            LEFT JOIN financial_categories c ON c.company_id=e.company_id AND c.id=e.category_id
            LEFT JOIN financial_categories p ON p.company_id=e.company_id AND p.id=c.parent_id
            WHERE e.company_id=:company AND
                ((e.payment_date IS NOT NULL AND e.payment_date BETWEEN :from AND :to)
                 OR (e.payment_date IS NULL AND e.due_date BETWEEN :from AND :to))
            """+centers.condition(company,resultCenterId,params,"e.result_center_id")+"""
            GROUP BY 1,2,3,4,5
            """;
        var flows=new Flows();
        jdbc.query(sql,params,rs->{
            flows.add(rs.getInt("month"),CashActivity.valueOf(rs.getString("activity")),"INCOME".equals(rs.getString("direction")),
                    CostBehavior.valueOf(rs.getString("cost")),rs.getBoolean("realized"),rs.getBigDecimal("amount"));
        });
        return flows;
    }

    /** F01 para a empresa: saldo inicial de todas as contas + realizado efetivo antes da data. */
    private BigDecimal balanceBefore(UUID company,LocalDate date) {
        var params=new MapSqlParameterSource().addValue("company",company).addValue("date",date);
        var balance=jdbc.queryForObject("""
            SELECT COALESCE((SELECT SUM(opening_balance) FROM financial_bank_accounts WHERE company_id=:company),0)
                 + COALESCE((SELECT SUM(CASE WHEN direction='INCOME' THEN COALESCE(actual_paid_amount,nominal_amount)
                                            ELSE -COALESCE(actual_paid_amount,nominal_amount) END)
                             FROM financial_entries
                             WHERE company_id=:company AND payment_date IS NOT NULL AND payment_date<:date),0)
            """,params,BigDecimal.class);
        return balance==null?zero():balance.setScale(SCALE,RoundingMode.UNNECESSARY);
    }

    private static BigDecimal zero() {
        return BigDecimal.ZERO.setScale(SCALE);
    }

    /** Valores do ano por mês, atividade, direção, fixo/variável e estado (realizado/aberto). */
    private static final class Flows {
        private record Key(int month,CashActivity activity,boolean income,CostBehavior cost,boolean realized) { }
        private final Map<Key,BigDecimal> amounts=new java.util.HashMap<>();

        void add(int month,CashActivity activity,boolean income,CostBehavior cost,boolean realized,BigDecimal amount) {
            amounts.merge(new Key(month,activity,income,cost,realized),amount.setScale(SCALE,RoundingMode.UNNECESSARY),BigDecimal::add);
        }

        /** Soma do mês filtrando atividade/direção e, se informado, fixo/variável. */
        BigDecimal amount(int month,CashActivity activity,boolean income,CostBehavior cost,Mode mode) {
            var total=zero();
            for(var entry:amounts.entrySet()) {
                var key=entry.getKey();
                if(key.month()!=month || key.income()!=income)continue;
                if(activity!=null && key.activity()!=activity)continue;
                if(cost!=null && key.cost()!=cost)continue;
                if(mode==Mode.REALIZED && !key.realized() || mode==Mode.OPEN && key.realized())continue;
                total=total.add(entry.getValue());
            }
            return total;
        }

        BigDecimal net(int month,CashActivity activity,Mode mode) {
            return amount(month,activity,true,null,mode).subtract(amount(month,activity,false,null,mode));
        }
    }

    /** Coluna do demonstrativo: um mês, um trimestre recortado pelo período ou o período inteiro. */
    public record Column(int firstMonth,int lastMonth) { }

    /** Valores por coluna, total do período e média mensal (null nas linhas de saldo). */
    public record Row(
            @JsonFormat(shape=JsonFormat.Shape.STRING) List<BigDecimal> values,
            @JsonFormat(shape=JsonFormat.Shape.STRING) BigDecimal total,
            @JsonFormat(shape=JsonFormat.Shape.STRING) BigDecimal average) {
        public Row { values=List.copyOf(values); }
    }

    public record ActivityRows(CashActivity activity,Row income,Row expense,Row net,
            Row incomeFixed,Row incomeVariable,Row expenseFixed,Row expenseVariable) { }

    public record Report(int year,int fromMonth,int toMonth,Mode mode,View view,List<Column> columns,
            List<ActivityRows> activities,Row freeCashFlow,Row variation,Row openingBalance,Row closingBalance,
            BalanceUnavailableReason balanceUnavailableReason) {
        public Report { columns=List.copyOf(columns);activities=List.copyOf(activities); }
    }
}
