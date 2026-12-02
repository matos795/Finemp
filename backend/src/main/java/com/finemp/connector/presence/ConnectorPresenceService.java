package com.finemp.connector.presence;

import com.finemp.access.AccountingFirmPermission;
import com.finemp.access.AccountingFirmPermissionAuthorizationService;
import com.finemp.access.CompanyPermission;
import com.finemp.access.CompanyPermissionAuthorizationService;
import com.finemp.administration.OrganizationAccessDeniedException;
import com.finemp.administration.SaasResourceNotFoundException;
import com.finemp.connector.ConnectorSourceOwnership;
import com.finemp.connector.agent.ConnectorLocalConfiguration;
import com.finemp.accounting.sync.execution.SyncRetryPolicy;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@ConditionalOnProperty(prefix = "finemp.connector", name = "enabled", havingValue = "true")
public class ConnectorPresenceService {
    private final ConnectorPresenceStore store;
    private final ConnectorSourceOwnership ownership;
    private final AccountingFirmPermissionAuthorizationService firms;
    private final CompanyPermissionAuthorizationService companies;
    private final Clock clock;
    private final Duration onlineWindow;

    public ConnectorPresenceService(
            ConnectorPresenceStore store,
            ConnectorSourceOwnership ownership,
            AccountingFirmPermissionAuthorizationService firms,
            CompanyPermissionAuthorizationService companies,
            SyncRetryPolicy retryPolicy,
            @Qualifier("identityClock") Clock clock) {
        this.store = store;
        this.ownership = ownership;
        this.firms = firms;
        this.companies = companies;
        this.clock = clock;
        this.onlineWindow = onlineWindow(retryPolicy);
    }

    @Transactional(readOnly = true)
    public ConnectorPresenceResponse get(UUID actor, UUID firm, UUID source) {
        if (!firms.hasPermission(actor, firm, AccountingFirmPermission.CONNECTOR_MANAGE)) {
            throw new OrganizationAccessDeniedException();
        }

        var company = ownership.activeCompany(firm, source, true)
                .orElseThrow(() -> new SaasResourceNotFoundException("Accounting source"));
        if (!companies.hasFreshPermission(actor, company, CompanyPermission.QUESTOR_SYNC)) {
            throw new OrganizationAccessDeniedException();
        }

        return ConnectorPresenceResponse.from(
                store.find(source),
                clock.instant(),
                onlineWindow);
    }

    static Duration onlineWindow(SyncRetryPolicy retryPolicy) {
        if (retryPolicy == null) {
            throw new IllegalArgumentException("Sync retry policy is required.");
        }
        return retryPolicy.leaseDuration()
                .dividedBy(3)
                .plusSeconds(ConnectorLocalConfiguration.MAX_POLL_SECONDS)
                .plusSeconds(ConnectorPresenceStore.WRITE_THROTTLE_SECONDS);
    }
}
