package com.finemp.connector.manager;

import static org.assertj.core.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class ConnectorManagerAddCompanyDialogContractTest {

    @Test
    void dialogSupportsExistingOrDedicatedFirebirdConnectionWithoutRequestingCompanyIdentity() throws Exception {
        String dialog = Files.readString(Path.of(
                "src/main/java/com/finemp/connector/manager/ConnectorManagerAddCompanyDialog.java"));
        String frame = Files.readString(Path.of(
                "src/main/java/com/finemp/connector/manager/ConnectorManagerFrame.java"));

        assertThat(dialog)
                .contains(
                        "ID da fonte FINEMP",
                        "Usar conexão existente",
                        "Configurar nova conexão Firebird",
                        "Fonte modelo",
                        "Credencial do Connector",
                        "Endereço JDBC Firebird",
                        "Usuário Firebird",
                        "Senha Firebird",
                        "cofre DPAPI",
                        "CODIGOEMPRESA e CNPJ vêm da fonte autenticada no FINEMP",
                        "service.addProfile(request)",
                        "service.addConnectionProfile(request)")
                .doesNotContain(
                        "CNPJ:",
                        "CODIGOEMPRESA:");

        assertThat(frame)
                .contains(
                        "Adicionar empresa",
                        "limite de 8 fontes",
                        "ConnectorManagerAddCompanyDialog");
    }
}
