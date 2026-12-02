package com.finemp.finance.reporting;

import com.finemp.access.*;
import com.finemp.administration.OrganizationAccessDeniedException;
import com.finemp.finance.category.FinancialDirection;
import com.fasterxml.jackson.annotation.JsonFormat;
import java.math.*;
import java.time.*;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.namedparam.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

/** As-of report of current stored title state, not an event-sourced historical reconstruction. */
@Service
@ConditionalOnProperty(prefix="finemp.finance.aging",name="enabled",havingValue="true")
@Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ,timeout=5)
public class OpenTitlesAgingService {
    private final CompanyPermissionAuthorizationService permissions;private final NamedParameterJdbcTemplate jdbc;private final ResultCenterSubtreeFilter centers;
    public OpenTitlesAgingService(CompanyPermissionAuthorizationService permissions,NamedParameterJdbcTemplate jdbc,ResultCenterSubtreeFilter centers){this.permissions=permissions;this.jdbc=jdbc;this.centers=centers;}
    public Report report(UUID actor,UUID company,FinancialDirection direction,LocalDate asOf,Scope scope){
        return report(actor,company,direction,asOf,scope,null);
    }
    /** Com centro: só títulos do centro e dos subcentros (#668). */
    public Report report(UUID actor,UUID company,FinancialDirection direction,LocalDate asOf,Scope scope,UUID resultCenterId){
        if(actor==null || company==null || !permissions.hasFreshPermission(actor,company,CompanyPermission.FINANCIAL_ENTRY_VIEW) && !permissions.hasFreshPermission(actor,company,CompanyPermission.FINANCIAL_ENTRY_MANAGE))throw new OrganizationAccessDeniedException();
        if(direction==null || asOf==null || asOf.getYear()<1 || asOf.getYear()>9999 || scope==null)throw new IllegalArgumentException("Parâmetros de aging inválidos.");
        var params=new MapSqlParameterSource().addValue("company",company).addValue("direction",direction.name()).addValue("asOf",asOf).addValue("competence",YearMonth.from(asOf).toString());
        String sql="""
            SELECT CASE WHEN days_late<=0 AND days_late>=-30 THEN 'DUE_0_30'
                WHEN days_late<=0 AND days_late>=-60 THEN 'DUE_31_60'
                WHEN days_late<=0 AND days_late>=-90 THEN 'DUE_61_90'
                WHEN days_late<=0 THEN 'DUE_OVER_90'
                WHEN days_late<=30 THEN 'OVERDUE_1_30'
                WHEN days_late<=60 THEN 'OVERDUE_31_60'
                WHEN days_late<=90 THEN 'OVERDUE_61_90'
                ELSE 'OVERDUE_OVER_90' END AS band,
                count(*) AS item_count,sum(nominal_amount) AS amount
            FROM (SELECT CAST(:asOf AS date)-due_date AS days_late,nominal_amount FROM financial_entries
                WHERE company_id=:company AND direction=:direction AND (payment_date IS NULL OR payment_date>CAST(:asOf AS date))
            """+(scope==Scope.COMPETENCE?" AND competence<=:competence":"")+centers.condition(company,resultCenterId,params)+") titles GROUP BY band";
        var data=new EnumMap<Band,BandTotal>(Band.class);jdbc.query(sql,params,rs->{var band=Band.valueOf(rs.getString("band"));data.put(band,new BandTotal(band,rs.getLong("item_count"),rs.getBigDecimal("amount").setScale(2,RoundingMode.UNNECESSARY),null));});
        var raw=Arrays.stream(Band.values()).map(band->data.getOrDefault(band,new BandTotal(band,0,BigDecimal.ZERO.setScale(2),null))).toList();
        BigDecimal rawTotal=raw.stream().map(BandTotal::amount).reduce(BigDecimal.ZERO.setScale(2),BigDecimal::add);
        // % de cada faixa sobre o total em aberto (#676), com a mesma regra dos percentuais da Apresentação.
        var bands=raw.stream().map(band->new BandTotal(band.band(),band.count(),band.amount(),percent(band.amount(),rawTotal))).toList();
        long count=bands.stream().mapToLong(BandTotal::count).sum();BigDecimal total=bands.stream().map(BandTotal::amount).reduce(BigDecimal.ZERO.setScale(2),BigDecimal::add);
        var overdue=bands.stream().filter(band->Set.of(Band.OVERDUE_1_30,Band.OVERDUE_31_60,Band.OVERDUE_61_90,Band.OVERDUE_OVER_90).contains(band.band())).toList();
        long overdueCount=overdue.stream().mapToLong(BandTotal::count).sum();BigDecimal overdueAmount=overdue.stream().map(BandTotal::amount).reduce(BigDecimal.ZERO.setScale(2),BigDecimal::add);
        var due30=data.getOrDefault(Band.DUE_0_30,new BandTotal(Band.DUE_0_30,0,BigDecimal.ZERO.setScale(2),null));return new Report(asOf,direction,scope,count,total,overdueCount,overdueAmount,due30.count(),due30.amount(),bands,
                percent(overdueAmount,total));
    }
    public enum Scope { ALL,COMPETENCE }
    public enum Band {
        DUE_0_30(-30,0),DUE_31_60(-60,-31),DUE_61_90(-90,-61),DUE_OVER_90(Integer.MIN_VALUE,-91),
        OVERDUE_1_30(1,30),OVERDUE_31_60(31,60),OVERDUE_61_90(61,90),OVERDUE_OVER_90(91,Integer.MAX_VALUE);
        private final int minDays,maxDays;
        Band(int minDays,int maxDays){this.minDays=minDays;this.maxDays=maxDays;}
        public int minDays(){return minDays;}
        public int maxDays(){return maxDays;}
        public static Band forDays(int days){if(days<=0)return days>=-30?DUE_0_30:days>=-60?DUE_31_60:days>=-90?DUE_61_90:DUE_OVER_90;return days<=30?OVERDUE_1_30:days<=60?OVERDUE_31_60:days<=90?OVERDUE_61_90:OVERDUE_OVER_90;}
    }
    private static BigDecimal percent(BigDecimal part,BigDecimal total){return total.signum()==0?null:part.multiply(BigDecimal.valueOf(100)).divide(total,1,RoundingMode.HALF_UP);}
    public record BandTotal(Band band,long count,@JsonFormat(shape=JsonFormat.Shape.STRING) BigDecimal amount,
            /** Valor da faixa ÷ total em aberto × 100, 1 casa; null sem títulos. */
            @JsonFormat(shape=JsonFormat.Shape.STRING) BigDecimal percent){}
    public record Report(LocalDate asOf,FinancialDirection direction,Scope scope,long totalCount,@JsonFormat(shape=JsonFormat.Shape.STRING) BigDecimal totalAmount,
            long overdueCount,@JsonFormat(shape=JsonFormat.Shape.STRING) BigDecimal overdueAmount,long dueWithin30Count,@JsonFormat(shape=JsonFormat.Shape.STRING) BigDecimal dueWithin30Amount,List<BandTotal> bands,
            /** Vencidos ÷ total × 100, 1 casa (regra da Apresentação); null sem títulos. */
            @JsonFormat(shape=JsonFormat.Shape.STRING) BigDecimal overduePercent){public Report{bands=List.copyOf(bands);}}
}
