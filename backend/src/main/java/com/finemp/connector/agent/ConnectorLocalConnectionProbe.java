package com.finemp.connector.agent;

import com.finemp.accounting.reading.AccountingReadRequest;
import com.finemp.accounting.source.AccountingSourceType;
import com.finemp.integration.questor.QuestorConnectionProbe;
import com.finemp.integration.questor.QuestorConnectionProvider;
import java.time.Duration;
import java.time.LocalDate;

/** Local pre-commit probe for a new Firebird connection. No profile lock or write path is used. */
final class ConnectorLocalConnectionProbe {

    private static final LocalDate IDENTITY_ONLY_DATE = LocalDate.of(2000, 1, 1);

    private ConnectorLocalConnectionProbe() {
    }

    static void verify(
            ConnectorLocalConfiguration.Profile profile,
            ConnectorSecretSource secrets) {
        if (profile == null || secrets == null) {
            throw new ConnectorClientException(ConnectorClientException.Kind.CONFIGURATION);
        }

        ConnectorLocalProfile.validateSecrets(profile, secrets);

        try (var transport = new ConnectorHttpsTransport(
                profile.origin(),
                () -> ConnectorLocalProfile.connectorToken(profile, secrets),
                Duration.ofSeconds(profile.httpSeconds()))) {
            var session = new FinempConnectorClient(
                    transport,
                    profile.sourceId(),
                    profile.maxRecords())
                    .session();

            if (session.companyId() == null
                    || session.sourceType() != AccountingSourceType.QUESTOR
                    || session.externalCompanyReference() == null
                    || session.expectedCompanyCnpj() == null) {
                throw new ConnectorClientException(ConnectorClientException.Kind.PROTOCOL);
            }

            var request = new AccountingReadRequest(
                    profile.sourceId(),
                    session.companyId(),
                    session.sourceType(),
                    session.externalCompanyReference(),
                    session.expectedCompanyCnpj(),
                    IDENTITY_ONLY_DATE,
                    IDENTITY_ONLY_DATE);

            new QuestorConnectionProbe(
                    new QuestorConnectionProvider(
                            () -> ConnectorLocalProfile.connectionProperties(profile, secrets)),
                    profile.identity(),
                    profile.querySeconds())
                    .verify(request);
        }
    }
}
