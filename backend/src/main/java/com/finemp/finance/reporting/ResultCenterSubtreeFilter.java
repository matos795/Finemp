package com.finemp.finance.reporting;

import com.finemp.administration.SaasResourceNotFoundException;
import com.finemp.finance.center.ResultCenterRepository;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.stereotype.Component;

/**
 * Filtro "centro/subárvore" dos relatórios: um centro inclui os subcentros,
 * pelo prefixo do código (`código` ou `código.%`), a mesma regra do filtro de
 * Lançamentos. O centro precisa pertencer à empresa; caso contrário, 404.
 */
@Component
public class ResultCenterSubtreeFilter {
    private final ResultCenterRepository centers;

    public ResultCenterSubtreeFilter(ResultCenterRepository centers) {
        this.centers=centers;
    }

    /**
     * Condição SQL sobre `financial_entries` (sem alias) e parâmetros; vazio sem centro.
     * Exige o parâmetro `:company` já presente na consulta.
     */
    public String condition(UUID company,UUID centerId,MapSqlParameterSource params) {
        if(centerId==null)return "";
        var code=centers.findCurrentCode(company,centerId).orElseThrow(()->new SaasResourceNotFoundException("Centro de resultado"));
        params.addValue("centerCode",code).addValue("centerPrefix",code+".%");
        return " AND EXISTS (SELECT 1 FROM operational_result_centers rc WHERE rc.company_id=:company"
                +" AND rc.id=financial_entries.result_center_id AND (rc.code=:centerCode OR rc.code LIKE :centerPrefix))";
    }
}
