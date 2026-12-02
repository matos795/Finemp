package com.finemp.connector.manager;

import static org.assertj.core.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class ConnectorManagerUpdateCredentialDialogContractTest {

    @Test
    void dialogKeepsRotationFlowFocusedOnSourceAndNewFinempCredential() throws Exception {
        String dialog = Files.readString(Path.of(
                "src/main/java/com/finemp/connector/manager/ConnectorManagerUpdateCredentialDialog.java"));
        String frame = Files.readString(Path.of(
                "src/main/java/com/finemp/connector/manager/ConnectorManagerFrame.java"));

        assertThat(dialog)
                .contains(
                        "Atualizar credencial",
                        "depois de <b>Rotacionar</b>",
                        "Fonte configurada",
                        "Nova credencial do Connector",
                        "Conexão Firebird, código Questor e demais fontes não são alterados.",
                        "service.updateCredential(request)",
                        "source.setSelectedIndex(-1)")
                .doesNotContain(
                        "JDBC URL:",
                        "Caminho FDB:",
                        "Senha Firebird:",
                        "CODIGOEMPRESA:");

        assertThat(frame)
                .contains(
                        "new JButton(\"Atualizar credencial\")",
                        "ConnectorManagerUpdateCredentialDialog",
                        "lastSources.sources().isEmpty()");
    }
}
