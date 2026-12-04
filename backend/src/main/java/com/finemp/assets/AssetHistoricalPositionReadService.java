package com.finemp.assets;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Posição patrimonial histórica dos Bens.
 *
 * <p>Não autoriza usuário nem expõe HTTP. O chamador autoriza sua própria
 * capability antes de usar esta leitura. Assim, Bens continua dono da regra
 * aquisição/depreciação/baixa, enquanto relatórios apenas agregam o resultado.
 */
@Service
@Transactional(readOnly = true)
public class AssetHistoricalPositionReadService {

    private static final BigDecimal ZERO = new BigDecimal("0.00");

    private final AssetRepository assets;
    private final AssetDisposalRepository disposals;

    public AssetHistoricalPositionReadService(
            AssetRepository assets,
            AssetDisposalRepository disposals) {
        this.assets = assets;
        this.disposals = disposals;
    }

    public Position read(UUID companyId, LocalDate asOf) {
        if (companyId == null || asOf == null) {
            throw new IllegalArgumentException("Posição patrimonial de Bens inválida.");
        }

        Map<UUID, LocalDate> disposalDates = new HashMap<>();
        for (var disposal : disposals.findAllActive(companyId)) {
            disposalDates.put(disposal.getAsset().getId(), disposal.getDisposalDate());
        }

        long count = 0;
        BigDecimal acquisition = ZERO;
        BigDecimal book = ZERO;
        BigDecimal monthly = ZERO;

        try (var stream = assets.streamByCompany(companyId)) {
            var iterator = stream.iterator();
            while (iterator.hasNext()) {
                Asset asset = iterator.next();
                LocalDate disposalDate = disposalDates.get(asset.getId());

                if (!participates(asset, disposalDate, asOf)) {
                    continue;
                }

                count += 1;
                acquisition = acquisition.add(asset.getAcquisitionValue());

                var input = asset.depreciationInput(disposalDate);
                book = book.add(AssetDepreciationCalculator.bookValue(input, asOf));
                monthly = monthly.add(
                        AssetDepreciationCalculator.depreciationForMonth(
                                input,
                                YearMonth.from(asOf)));
            }
        }

        return new Position(
                count,
                money(acquisition),
                money(book),
                money(monthly));
    }

    private static boolean participates(
            Asset asset,
            LocalDate disposalDate,
            LocalDate asOf) {
        if (asset.getAcquisitionDate().isAfter(asOf)) {
            return false;
        }

        // Estado legado sem fato datado não pode ser posicionado historicamente.
        if (asset.getStatus() == AssetStatus.DISPOSED && disposalDate == null) {
            return false;
        }

        // Regra homologada em #783/#792: na própria data da baixa já não participa.
        return disposalDate == null || disposalDate.isAfter(asOf);
    }

    private static BigDecimal money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    public record Position(
            long activeCount,
            BigDecimal acquisitionValue,
            BigDecimal bookValue,
            BigDecimal monthlyDepreciation) {

        public Position {
            if (activeCount < 0
                    || acquisitionValue == null
                    || bookValue == null
                    || monthlyDepreciation == null) {
                throw new IllegalArgumentException(
                        "Posição patrimonial de Bens inválida.");
            }
        }
    }
}
