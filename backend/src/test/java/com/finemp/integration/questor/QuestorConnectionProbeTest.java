package com.finemp.integration.questor;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.finemp.accounting.reading.AccountingIdentityConfigurationException;
import com.finemp.accounting.reading.AccountingIdentityMismatchException;
import com.finemp.accounting.reading.AccountingReadRequest;
import com.finemp.accounting.source.AccountingSourceType;
import java.sql.*;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class QuestorConnectionProbeTest {

    @Test
    void shouldVerifyReadOnlyTransactionAndExpectedCompanyIdentityWithoutCommit() throws Exception {
        var fixture = fixture(true, 57, "57575757000157");
        var request = request("57", "57575757000157");

        new QuestorConnectionProbe(
                fixture.provider,
                new QuestorIdentityMapping("ESTAB", "CODIGOEMPRESA", "CNPJ"),
                30)
                .verify(request);

        verify(fixture.connection).setReadOnly(true);
        verify(fixture.connection).setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
        verify(fixture.connection).setAutoCommit(false);
        verify(fixture.connection).isReadOnly();
        verify(fixture.statement).setInt(1, 57);
        verify(fixture.connection).rollback();
        verify(fixture.connection).close();
        verify(fixture.connection, never()).commit();
    }

    @Test
    void shouldRejectAConnectionThatDoesNotRemainReadOnlyBeforeIdentitySql() throws Exception {
        var fixture = fixture(false, 57, "57575757000157");

        assertThatThrownBy(() -> new QuestorConnectionProbe(
                fixture.provider,
                new QuestorIdentityMapping("ESTAB", "CODIGOEMPRESA", "CNPJ"),
                30)
                .verify(request("57", "57575757000157")))
                .isInstanceOf(AccountingIdentityConfigurationException.class);

        verify(fixture.connection).rollback();
        verify(fixture.connection).close();
        verify(fixture.connection, never()).prepareStatement(anyString());
        verify(fixture.connection, never()).commit();
    }

    @Test
    void shouldRejectAnotherCompanyIdentityWithoutExposingObservedValues() throws Exception {
        var fixture = fixture(true, 57, "99999999000199");

        assertThatThrownBy(() -> new QuestorConnectionProbe(
                fixture.provider,
                new QuestorIdentityMapping("ESTAB", "CODIGOEMPRESA", "CNPJ"),
                30)
                .verify(request("57", "57575757000157")))
                .isInstanceOf(AccountingIdentityMismatchException.class)
                .hasMessageNotContaining("99999999000199")
                .hasMessageNotContaining("57575757000157");

        verify(fixture.connection).rollback();
        verify(fixture.connection).close();
        verify(fixture.connection, never()).commit();
    }

    private Fixture fixture(boolean readOnly, int observedCode, String observedCnpj) throws Exception {
        var provider = mock(QuestorConnectionProvider.class);
        var connection = mock(Connection.class);
        var metadata = mock(DatabaseMetaData.class);
        var tables = mock(ResultSet.class);
        var columns = mock(ResultSet.class);
        var statement = mock(PreparedStatement.class);
        var result = mock(ResultSet.class);

        when(provider.openConnection()).thenReturn(connection);
        when(connection.isReadOnly()).thenReturn(readOnly);
        when(connection.getMetaData()).thenReturn(metadata);
        when(metadata.getSearchStringEscape()).thenReturn("\\");
        when(metadata.getTables(isNull(), isNull(), anyString(), any(String[].class))).thenReturn(tables);
        when(tables.next()).thenReturn(true, false);
        when(tables.getString("TABLE_NAME")).thenReturn("ESTAB");
        when(metadata.getColumns(isNull(), isNull(), anyString(), eq("%"))).thenReturn(columns);
        when(columns.next()).thenReturn(true, true, false);
        when(columns.getString("TABLE_NAME")).thenReturn("ESTAB");
        when(columns.getString("COLUMN_NAME")).thenReturn("CODIGOEMPRESA", "CNPJ");
        when(columns.getInt("DATA_TYPE")).thenReturn(Types.INTEGER, Types.VARCHAR);
        when(columns.getInt("DECIMAL_DIGITS")).thenReturn(0);
        when(columns.getInt("COLUMN_SIZE")).thenReturn(14);
        when(connection.prepareStatement(anyString())).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(result);
        when(result.next()).thenReturn(true, false);
        when(result.getInt("FINEMP_OBS_REF")).thenReturn(observedCode);
        when(result.getString("FINEMP_OBS_CNPJ")).thenReturn(observedCnpj);

        return new Fixture(provider, connection, statement);
    }

    private AccountingReadRequest request(String externalReference, String cnpj) {
        return new AccountingReadRequest(
                UUID.fromString("57575757-5757-4757-8757-575757575757"),
                UUID.fromString("58585858-5858-4858-8858-585858585858"),
                AccountingSourceType.QUESTOR,
                externalReference,
                cnpj,
                LocalDate.of(2026, 7, 1),
                LocalDate.of(2026, 7, 1));
    }

    private record Fixture(
            QuestorConnectionProvider provider,
            Connection connection,
            PreparedStatement statement) {
    }
}
