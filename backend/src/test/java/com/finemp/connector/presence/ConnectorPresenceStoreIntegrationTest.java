package com.finemp.connector.presence;

import static org.assertj.core.api.Assertions.*;

import com.finemp.TestcontainersConfiguration;
import com.finemp.accounting.source.AccountingSource;
import com.finemp.accounting.source.AccountingSourceRepository;
import com.finemp.accounting.source.AccountingSourceType;
import com.finemp.accountingfirm.AccountingFirm;
import com.finemp.accountingfirm.AccountingFirmRepository;
import com.finemp.client.Client;
import com.finemp.client.ClientRepository;
import com.finemp.company.Company;
import com.finemp.company.CompanyRepository;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class ConnectorPresenceStoreIntegrationTest {
    @Autowired private ConnectorPresenceStore store;
    @Autowired private AccountingFirmRepository firms;
    @Autowired private ClientRepository clients;
    @Autowired private CompanyRepository companies;
    @Autowired private AccountingSourceRepository sources;

    private UUID sourceId;
    private UUID otherSourceId;

    @BeforeEach
    void prepare() {
        var firm = firms.saveAndFlush(new AccountingFirm("Synthetic Presence Firm", true));
        var client = clients.saveAndFlush(new Client(firm, "Synthetic Presence Client", true));
        var company = companies.saveAndFlush(
                new Company(client, "Synthetic Presence Company", "49494949000149"));
        sourceId = sources.saveAndFlush(
                new AccountingSource(company, AccountingSourceType.QUESTOR, "presence-a", true)).getId();
        otherSourceId = sources.saveAndFlush(
                new AccountingSource(company, AccountingSourceType.QUESTOR, "presence-b", true)).getId();
    }

    @Test
    void shouldThrottleSameActivityButPersistActivityTransitionsAndKeepSourcesIsolated() {
        var start = Instant.parse("2026-12-02T12:00:00Z");

        store.markSeen(sourceId, ConnectorPresenceActivity.POLL, 1, start);
        store.markSeen(sourceId, ConnectorPresenceActivity.POLL, 1, start.plusSeconds(10));

        assertThat(store.find(sourceId)).get().satisfies(value -> {
            assertThat(value.lastSeenAt()).isEqualTo(start);
            assertThat(value.lastActivity()).isEqualTo(ConnectorPresenceActivity.POLL);
            assertThat(value.protocolVersion()).isEqualTo(1);
        });
        assertThat(store.find(otherSourceId)).isEmpty();

        store.markSeen(sourceId, ConnectorPresenceActivity.SYNC, 1, start.plusSeconds(11));
        assertThat(store.find(sourceId)).get().satisfies(value -> {
            assertThat(value.lastSeenAt()).isEqualTo(start.plusSeconds(11));
            assertThat(value.lastActivity()).isEqualTo(ConnectorPresenceActivity.SYNC);
        });

        store.markSeen(sourceId, ConnectorPresenceActivity.SYNC, 1, start.plusSeconds(29));
        assertThat(store.find(sourceId)).get()
                .extracting(ConnectorSourcePresence::lastSeenAt)
                .isEqualTo(start.plusSeconds(11));

        store.markSeen(sourceId, ConnectorPresenceActivity.SYNC, 1, start.plusSeconds(41));
        assertThat(store.find(sourceId)).get()
                .extracting(ConnectorSourcePresence::lastSeenAt)
                .isEqualTo(start.plusSeconds(41));

        // A slower request that started earlier must never move presence backwards,
        // even if it carries a different activity and reaches PostgreSQL later.
        store.markSeen(sourceId, ConnectorPresenceActivity.POLL, 1, start.plusSeconds(12));
        assertThat(store.find(sourceId)).get().satisfies(value -> {
            assertThat(value.lastSeenAt()).isEqualTo(start.plusSeconds(41));
            assertThat(value.lastActivity()).isEqualTo(ConnectorPresenceActivity.SYNC);
            assertThat(value.protocolVersion()).isEqualTo(1);
        });

        store.markSeen(otherSourceId, ConnectorPresenceActivity.POLL, 1, start.plusSeconds(42));
        assertThat(store.find(otherSourceId)).get().satisfies(value -> {
            assertThat(value.accountingSourceId()).isEqualTo(otherSourceId);
            assertThat(value.lastSeenAt()).isEqualTo(start.plusSeconds(42));
        });
    }
}
