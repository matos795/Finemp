package com.finemp.contracts;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Ingestão idempotente das taxas lidas do BCB/SGS (#804).
 *
 * <ul>
 *   <li>mês novo → grava com origem {@code BCB_SGS};</li>
 *   <li>mesmo valor já gravado pelo BCB/SGS → nada muda;</li>
 *   <li>qualquer divergência (revisão do BCB ou linha {@code MANUAL}) → preserva o
 *       existente e reporta o conflito. A política de precedência é PONTO ABERTO (#807);
 *       nada é sobrescrito silenciosamente.</li>
 * </ul>
 *
 * <p>Cada série roda na própria transação: a falha de uma não desfaz as outras. Não
 * aplica reajuste e não registra payload externo.</p>
 */
@Service
public class EconomicIndexRateIngestionService {

    private final EconomicIndexMonthlyRateRepository rates;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public EconomicIndexRateIngestionService(
            EconomicIndexMonthlyRateRepository rates,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this.rates = rates;
        this.transactions = new TransactionTemplate(transactionManager);
        // Transação própria por série mesmo quando chamado dentro de outra transação:
        // a falha de uma série não pode marcar a do chamador como rollback-only.
        this.transactions.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.clock = clock;
    }

    /** Lê e grava cada série de forma independente; o resultado traz uma linha por pedido. */
    public List<SeriesResult> refresh(
            EconomicIndexProvider provider,
            List<EconomicIndexProvider.Request> requests) {
        Objects.requireNonNull(provider, "provider");
        var results = new ArrayList<SeriesResult>();
        for (var request : List.copyOf(requests)) {
            try {
                results.add(ingest(provider.read(request)));
            } catch (RuntimeException failure) {
                results.add(SeriesResult.failed(request.type()));
            }
        }
        return results;
    }

    /** Grava uma série numa transação própria. */
    public SeriesResult ingest(EconomicIndexProvider.Response response) {
        Objects.requireNonNull(response, "response");
        return transactions.execute(status -> ingestInTransaction(response));
    }

    private SeriesResult ingestInTransaction(EconomicIndexProvider.Response response) {
        EconomicIndexType type = response.request().type();
        // Valida a série inteira antes de gravar: nada parcial por valor fora do contrato.
        var incoming = new ArrayList<EconomicIndexMonthlyValue>();
        for (var value : response.values()) {
            EconomicIndexMonthlyRate.normalize(value.percent());
            incoming.add(value);
        }

        Map<YearMonth, EconomicIndexMonthlyRate> existing = new HashMap<>();
        for (var rate : rates.findByTypeAndReferenceMonthIn(
                type,
                incoming.stream().map(value -> value.month().atDay(1)).toList())) {
            existing.put(rate.getMonth(), rate);
        }

        Instant now = Instant.now(clock);
        int inserted = 0;
        int unchanged = 0;
        var conflicts = new ArrayList<Conflict>();

        for (var value : incoming) {
            BigDecimal percent = EconomicIndexMonthlyRate.normalize(value.percent());
            var current = existing.get(value.month());
            if (current == null) {
                rates.save(new EconomicIndexMonthlyRate(
                        type,
                        value.month(),
                        percent,
                        EconomicIndexRateOrigin.BCB_SGS,
                        now));
                inserted++;
            } else if (current.getOrigin() == EconomicIndexRateOrigin.BCB_SGS
                    && current.getRatePercent().compareTo(percent) == 0) {
                unchanged++;
            } else {
                conflicts.add(new Conflict(
                        value.month(),
                        current.getOrigin(),
                        current.getRatePercent(),
                        percent));
            }
        }
        rates.flush();
        return new SeriesResult(type, inserted, unchanged, List.copyOf(conflicts), false);
    }

    /** Divergência preservada: o valor gravado continua valendo até decisão (#807). */
    public record Conflict(
            YearMonth month,
            EconomicIndexRateOrigin storedOrigin,
            BigDecimal storedPercent,
            BigDecimal incomingPercent) {
    }

    public record SeriesResult(
            EconomicIndexType type,
            int inserted,
            int unchanged,
            List<Conflict> conflicts,
            boolean failed) {

        static SeriesResult failed(EconomicIndexType type) {
            return new SeriesResult(type, 0, 0, List.of(), true);
        }
    }

    /** Leitura por intervalo: meses ausentes simplesmente não aparecem (nunca viram zero). */
    public List<EconomicIndexMonthlyRate> read(EconomicIndexType type, YearMonth start, YearMonth end) {
        if (type == null || start == null || end == null || end.isBefore(start)) {
            throw new IllegalArgumentException("Intervalo de índice econômico inválido.");
        }
        LocalDate from = start.atDay(1);
        LocalDate to = end.atDay(1);
        return transactions.execute(status ->
                rates.findByTypeAndReferenceMonthBetweenOrderByReferenceMonth(type, from, to));
    }
}
