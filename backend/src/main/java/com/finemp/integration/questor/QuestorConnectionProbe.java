package com.finemp.integration.questor;

import com.finemp.accounting.reading.AccountingIdentityConfigurationException;
import com.finemp.accounting.reading.AccountingIdentityMismatchException;
import com.finemp.accounting.reading.AccountingReadRequest;
import java.sql.SQLException;
import java.util.Objects;

/**
 * Safe local connectivity probe used before committing a new Connector profile.
 * It opens one read-only transaction, validates the configured identity mapping
 * and compares the observed company identity with the authenticated FINEMP source.
 */
public final class QuestorConnectionProbe {

    private final QuestorConnectionProvider provider;
    private final QuestorIdentityMapping mapping;
    private final int timeoutSeconds;

    public QuestorConnectionProbe(
            QuestorConnectionProvider provider,
            QuestorIdentityMapping mapping,
            int timeoutSeconds) {
        if (timeoutSeconds < 1 || timeoutSeconds > 120) {
            throw new IllegalArgumentException("Invalid Questor probe timeout.");
        }
        this.provider = Objects.requireNonNull(provider);
        this.mapping = Objects.requireNonNull(mapping);
        this.timeoutSeconds = timeoutSeconds;
    }

    public void verify(AccountingReadRequest request) {
        FirebirdQuestorCompanyIdentityReader.requireCode(request);
        try (var session = QuestorReadOnlySession.open(provider)) {
            if (!session.connection().isReadOnly()) {
                throw new AccountingIdentityConfigurationException();
            }

            var identity = new FirebirdQuestorCompanyIdentityReader(
                    provider,
                    mapping,
                    timeoutSeconds)
                    .readOn(session.connection(), request);

            if (!identity.matches(request)) {
                throw new AccountingIdentityMismatchException();
            }
        } catch (AccountingIdentityMismatchException mismatch) {
            throw new AccountingIdentityMismatchException();
        } catch (AccountingIdentityConfigurationException unsupported) {
            throw new AccountingIdentityConfigurationException();
        } catch (SQLException | RuntimeException unavailable) {
            throw new QuestorReadException("Questor connection probe unavailable.", null);
        }
    }
}
