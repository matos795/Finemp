package com.finemp.finance.reporting;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.finemp.access.CompanyPermission;
import com.finemp.access.CompanyPermissionAuthorizationService;
import com.finemp.administration.OrganizationAccessDeniedException;
import com.finemp.finance.category.CostBehavior;
import com.finemp.finance.category.FinancialDirection;
import com.finemp.finance.category.OperationalDreLine;
import com.finemp.finance.entry.FinancialEntryValues;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * DRE operacional do período (#666): a mesma DRE mensal (efeitos F06 e
 * subtotais F07), agregada por coluna, com total, média, AV%, margens,
 * cabeçalhos de soma e abertura por categoria. Calculada no servidor para a
 * tela não somar nada. Continua parcial: só efeitos de lançamentos
 * financeiros, nunca a DRE contábil do Questor.
 */
@Service
@ConditionalOnProperty(prefix="finemp.finance.operational-dre",name="enabled",havingValue="true")
@Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ,timeout=10)
public class OperationalDreStatementService {
    public enum View { MONTH, QUARTER, YEAR }

    private static final int SCALE=2;
    private static final List<OperationalDreLine> LINES=java.util.Arrays.stream(OperationalDreLine.values())
            .filter(line->line!=OperationalDreLine.NAO).toList();

    private final CompanyPermissionAuthorizationService permissions;
    private final NamedParameterJdbcTemplate jdbc;
    private final ResultCenterSubtreeFilter centers;

    public OperationalDreStatementService(CompanyPermissionAuthorizationService permissions,NamedParameterJdbcTemplate jdbc,ResultCenterSubtreeFilter centers) {
        this.permissions=permissions;
        this.jdbc=jdbc;
        this.centers=centers;
    }

    public Report report(UUID actor,UUID company,int year,int fromMonth,int toMonth,View view) {
        return report(actor,company,year,fromMonth,toMonth,view,null);
    }

    /** Com centro (#674): só efeitos de lançamentos do centro e dos subcentros. */
    public Report report(UUID actor,UUID company,int year,int fromMonth,int toMonth,View view,UUID resultCenterId) {
        if(actor==null || company==null
                || !permissions.hasFreshPermission(actor,company,CompanyPermission.FINANCIAL_ENTRY_VIEW)
                && !permissions.hasFreshPermission(actor,company,CompanyPermission.FINANCIAL_ENTRY_MANAGE))
            throw new OrganizationAccessDeniedException();
        if(year<1 || year>9999 || fromMonth<1 || toMonth>12 || fromMonth>toMonth || view==null)
            throw new IllegalArgumentException("Período da DRE operacional inválido.");

        var effects=effects(company,year,fromMonth,toMonth,resultCenterId);
        var columns=columns(fromMonth,toMonth,view);
        int monthCount=toMonth-fromMonth+1;

        // Valor de uma linha (e, opcionalmente, de uma categoria) num intervalo de meses.
        Function<Range,Map<OperationalDreLine,BigDecimal>> byLine=range->{
            var values=new EnumMap<OperationalDreLine,BigDecimal>(OperationalDreLine.class);
            for(var effect:effects)if(range.contains(effect.month()))values.merge(effect.line(),effect.amount(),BigDecimal::add);
            return values;
        };
        var columnValues=columns.stream().map(column->byLine.apply(new Range(column.firstMonth(),column.lastMonth()))).toList();
        var periodValues=byLine.apply(new Range(fromMonth,toMonth));
        var periodNetRevenue=F07.netRevenue(periodValues);

        var labels=categoryLabels(company);
        var lines=new ArrayList<LineRows>(LINES.size());
        for(var line:LINES) {
            var row=row(columnValues,periodValues,monthCount,periodNetRevenue,values->values.getOrDefault(line,zero()));
            var categoryIds=effects.stream().filter(e->e.line()==line).map(Effect::categoryId).distinct().toList();
            var categoryRows=new ArrayList<CategoryRow>(categoryIds.size());
            for(var categoryId:categoryIds) {
                var perColumn=columns.stream().map(column->sum(effects,line,categoryId,new Range(column.firstMonth(),column.lastMonth()))).toList();
                var total=sum(effects,line,categoryId,new Range(fromMonth,toMonth));
                var label=labels.getOrDefault(categoryId,new CategoryLabel("",""));
                categoryRows.add(new CategoryRow(categoryId,label.code(),label.name(),
                        new Row(perColumn,total,average(total,monthCount),percent(total,periodNetRevenue))));
            }
            categoryRows.sort(Comparator.comparing(CategoryRow::code,Comparator.nullsLast(Comparator.naturalOrder())).thenComparing(c->String.valueOf(c.categoryId())));
            lines.add(new LineRows(line,row,categoryRows));
        }

        var subtotals=new Subtotals(
                row(columnValues,periodValues,monthCount,periodNetRevenue,F07::netRevenue),
                row(columnValues,periodValues,monthCount,periodNetRevenue,F07::grossProfit),
                row(columnValues,periodValues,monthCount,periodNetRevenue,F07::ebitda),
                row(columnValues,periodValues,monthCount,periodNetRevenue,F07::ebit),
                row(columnValues,periodValues,monthCount,periodNetRevenue,F07::profitBeforeTax),
                row(columnValues,periodValues,monthCount,periodNetRevenue,F07::netResult));
        var operatingExpenses=row(columnValues,periodValues,monthCount,periodNetRevenue,F07::operatingExpenses);
        var financialResult=row(columnValues,periodValues,monthCount,periodNetRevenue,F07::financialResult);
        var margins=new Margins(
                margin(columnValues,periodValues,F07::grossProfit),
                margin(columnValues,periodValues,F07::ebitda),
                margin(columnValues,periodValues,F07::netResult));
        return new Report(year,fromMonth,toMonth,view,true,List.of("FINANCIAL_ENTRIES"),columns,lines,subtotals,operatingExpenses,financialResult,margins);
    }

    private static Row row(List<Map<OperationalDreLine,BigDecimal>> columns,Map<OperationalDreLine,BigDecimal> period,int monthCount,
            BigDecimal periodNetRevenue,Function<Map<OperationalDreLine,BigDecimal>,BigDecimal> value) {
        var values=columns.stream().map(value).toList();
        var total=value.apply(period);
        return new Row(values,total,average(total,monthCount),percent(total,periodNetRevenue));
    }

    private static MarginRow margin(List<Map<OperationalDreLine,BigDecimal>> columns,Map<OperationalDreLine,BigDecimal> period,
            Function<Map<OperationalDreLine,BigDecimal>,BigDecimal> numerator) {
        var values=new ArrayList<BigDecimal>(columns.size());
        for(var column:columns)values.add(percent(numerator.apply(column),F07.netRevenue(column)));
        return new MarginRow(values,percent(numerator.apply(period),F07.netRevenue(period)));
    }

    private static BigDecimal sum(List<Effect> effects,OperationalDreLine line,UUID categoryId,Range range) {
        var total=zero();
        for(var effect:effects)
            if(effect.line()==line && java.util.Objects.equals(effect.categoryId(),categoryId) && range.contains(effect.month()))
                total=total.add(effect.amount());
        return total;
    }

    /** Mesma regra das margens da Apresentação: × 100 ÷ receita líquida, 1 casa, null com base zero. */
    private static BigDecimal percent(BigDecimal numerator,BigDecimal netRevenue) {
        if(netRevenue.signum()==0)return null;
        return numerator.multiply(BigDecimal.valueOf(100)).divide(netRevenue,1,RoundingMode.HALF_UP);
    }

    private static BigDecimal average(BigDecimal total,int monthCount) {
        return total.divide(BigDecimal.valueOf(monthCount),SCALE,RoundingMode.HALF_UP);
    }

    private static List<Column> columns(int fromMonth,int toMonth,View view) {
        var columns=new ArrayList<Column>();
        switch(view) {
            case MONTH -> { for(int m=fromMonth;m<=toMonth;m++)columns.add(new Column(m,m)); }
            case YEAR -> columns.add(new Column(fromMonth,toMonth));
            case QUARTER -> {
                int m=fromMonth;
                while(m<=toMonth) {
                    int last=Math.min(((m-1)/3+1)*3,toMonth);
                    columns.add(new Column(m,last));
                    m=last+1;
                }
            }
        }
        return List.copyOf(columns);
    }

    /** Efeitos F06 do ano que caem no período, com a linha efetiva da categoria. */
    private List<Effect> effects(UUID company,int year,int fromMonth,int toMonth,UUID resultCenterId) {
        var first=YearMonth.of(year,fromMonth);
        var last=YearMonth.of(year,toMonth);
        var params=new MapSqlParameterSource()
                .addValue("company",company)
                .addValue("firstCompetence",first.toString())
                .addValue("lastCompetence",last.toString())
                .addValue("from",first.atDay(1))
                .addValue("to",last.atEndOfMonth());
        String sql="""
            SELECT e.*,COALESCE(c.dre_line,p.dre_line,'NAO') AS effective_dre
            FROM financial_entries e
            LEFT JOIN financial_categories c ON c.company_id=e.company_id AND c.id=e.category_id
            LEFT JOIN financial_categories p ON p.company_id=e.company_id AND p.id=c.parent_id
            WHERE e.company_id=:company
              AND (e.competence BETWEEN :firstCompetence AND :lastCompetence OR e.payment_date BETWEEN :from AND :to)
            """+centers.condition(company,resultCenterId,params,"e.result_center_id");
        var result=new ArrayList<Effect>();
        jdbc.query(sql,params,rs->{
            for(var effect:OperationalDreEntryEffects.calculate(values(rs),OperationalDreLine.valueOf(rs.getString("effective_dre")))) {
                var period=effect.period();
                if(period.getYear()!=year || period.getMonthValue()<fromMonth || period.getMonthValue()>toMonth)continue;
                result.add(new Effect(period.getMonthValue(),effect.line(),effect.categoryId(),effect.amount().setScale(SCALE,RoundingMode.UNNECESSARY)));
            }
        });
        return result;
    }

    private Map<UUID,CategoryLabel> categoryLabels(UUID company) {
        var labels=new HashMap<UUID,CategoryLabel>();
        jdbc.query("SELECT id,code,name FROM financial_categories WHERE company_id=:company",new MapSqlParameterSource("company",company),
                rs->{labels.put(rs.getObject("id",UUID.class),new CategoryLabel(rs.getString("code"),rs.getString("name")));});
        return labels;
    }

    private static FinancialEntryValues values(ResultSet rs)throws SQLException {
        var cost=rs.getString("cost_behavior_override");
        return new FinancialEntryValues(FinancialDirection.valueOf(rs.getString("direction")),rs.getString("description"),rs.getBigDecimal("nominal_amount"),
                rs.getObject("document_date",LocalDate.class),rs.getObject("entry_date",LocalDate.class),YearMonth.parse(rs.getString("competence")),rs.getObject("due_date",LocalDate.class),
                rs.getObject("payment_date",LocalDate.class),rs.getBigDecimal("actual_paid_amount"),rs.getObject("bank_account_id",UUID.class),rs.getObject("category_id",UUID.class),
                rs.getObject("partner_id",UUID.class),rs.getObject("result_center_id",UUID.class),cost==null?null:CostBehavior.valueOf(cost),rs.getString("payment_method"),rs.getString("document_number"),rs.getString("notes"));
    }

    private static BigDecimal zero() {
        return BigDecimal.ZERO.setScale(SCALE);
    }

    /** Fórmulas F07, iguais a {@link OperationalDreMonthlyReadService.Report#subtotals()}. */
    private static final class F07 {
        static BigDecimal sum(Map<OperationalDreLine,BigDecimal> values,OperationalDreLine... lines) {
            var total=zero();
            for(var line:lines)total=total.add(values.getOrDefault(line,zero()));
            return total;
        }
        static BigDecimal netRevenue(Map<OperationalDreLine,BigDecimal> v) { return sum(v,OperationalDreLine.REC,OperationalDreLine.DED); }
        static BigDecimal grossProfit(Map<OperationalDreLine,BigDecimal> v) { return netRevenue(v).add(sum(v,OperationalDreLine.CUS)); }
        static BigDecimal operatingExpenses(Map<OperationalDreLine,BigDecimal> v) {
            return sum(v,OperationalDreLine.DCOM,OperationalDreLine.DADM,OperationalDreLine.DPES,OperationalDreLine.DTRI,OperationalDreLine.OUT);
        }
        static BigDecimal ebitda(Map<OperationalDreLine,BigDecimal> v) { return grossProfit(v).add(operatingExpenses(v)); }
        static BigDecimal ebit(Map<OperationalDreLine,BigDecimal> v) { return ebitda(v).add(sum(v,OperationalDreLine.DEP)); }
        static BigDecimal financialResult(Map<OperationalDreLine,BigDecimal> v) { return sum(v,OperationalDreLine.RFIN,OperationalDreLine.DFIN); }
        static BigDecimal profitBeforeTax(Map<OperationalDreLine,BigDecimal> v) { return ebit(v).add(financialResult(v)); }
        static BigDecimal netResult(Map<OperationalDreLine,BigDecimal> v) { return profitBeforeTax(v).add(sum(v,OperationalDreLine.IR)); }
    }

    private record Range(int first,int last) {
        boolean contains(int month) { return month>=first && month<=last; }
    }

    private record Effect(int month,OperationalDreLine line,UUID categoryId,BigDecimal amount) { }

    private record CategoryLabel(String code,String name) { }

    public record Column(int firstMonth,int lastMonth) { }

    /** Valores por coluna, total, média mensal e AV% (sobre a receita líquida do período). */
    public record Row(
            @JsonFormat(shape=JsonFormat.Shape.STRING) List<BigDecimal> values,
            @JsonFormat(shape=JsonFormat.Shape.STRING) BigDecimal total,
            @JsonFormat(shape=JsonFormat.Shape.STRING) BigDecimal average,
            @JsonFormat(shape=JsonFormat.Shape.STRING) BigDecimal verticalPercent) {
        public Row { values=List.copyOf(values); }
    }

    /** Margem (%) por coluna e no total; null quando a receita líquida é zero. */
    public record MarginRow(@JsonFormat(shape=JsonFormat.Shape.STRING) List<BigDecimal> values,
            @JsonFormat(shape=JsonFormat.Shape.STRING) BigDecimal total) {
        public MarginRow { values=java.util.Collections.unmodifiableList(new ArrayList<>(values)); }
    }

    public record CategoryRow(UUID categoryId,String code,String name,Row row) { }

    public record LineRows(OperationalDreLine line,Row row,List<CategoryRow> categories) {
        public LineRows { categories=List.copyOf(categories); }
    }

    public record Subtotals(Row netRevenue,Row grossProfit,Row ebitda,Row ebit,Row profitBeforeTax,Row netResult) { }

    public record Margins(MarginRow gross,MarginRow ebitda,MarginRow net) { }

    public record Report(int year,int fromMonth,int toMonth,View view,boolean partial,List<String> coverage,List<Column> columns,
            List<LineRows> lines,Subtotals subtotals,Row operatingExpenses,Row financialResult,Margins margins) {
        public Report { coverage=List.copyOf(coverage);columns=List.copyOf(columns);lines=List.copyOf(lines); }
    }
}
