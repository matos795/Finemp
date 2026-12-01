package com.finemp.connector.manager;

import static org.assertj.core.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class ConnectorManagerAddCompanyDialogContractTest {

    @Test
    void dialogKeepsOperatorFlowFocusedOnSourceCredentialAndExistingConnection() throws Exception {
        String dialog = Files.readString(Path.of(
                "src/main/java/com/finemp/connector/manager/ConnectorManagerAddCompanyDialog.java"));
        String frame = Files.readString(Path.of(
                "src/main/java/com/finemp/connector/manager/ConnectorManagerFrame.java"));

        assertThat(dialog)
                .contains(
                        "ID da fonte FINEMP",
                        "Usar conexão desta fonte",
                        "Credencial do Connector",
                        "Não informe CODIGOEMPRESA, CNPJ ou senha do Questor aqui.",
                        "Validando e adicionando a empresa")
                .doesNotContain(
                        "JDBC URL:",
                        "Caminho FDB:",
                        "Senha Firebird:");

        assertThat(frame)
                .contains(
                        "Adicionar empresa",
                        "limite de 8 fontes",
                        "ConnectorManagerAddCompanyDialog");
    }
}
