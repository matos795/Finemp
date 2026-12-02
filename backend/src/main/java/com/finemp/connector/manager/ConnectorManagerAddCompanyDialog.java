package com.finemp.connector.manager;

import java.awt.BorderLayout;
import java.awt.Dialog;
import java.awt.FlowLayout;
import java.awt.Frame;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import javax.swing.WindowConstants;

final class ConnectorManagerAddCompanyDialog extends JDialog {

    private final ConnectorManagerService service;
    private final Runnable onSuccess;
    private final JTextField sourceId = new JTextField(36);
    private final JComboBox<ConnectionMode> connectionMode = new JComboBox<>(ConnectionMode.values());
    private final JComboBox<SourceOption> template = new JComboBox<>();
    private final JPasswordField credential = new JPasswordField(43);
    private final JTextField jdbcUrl = new JTextField(43);
    private final JTextField jdbcUser = new JTextField(28);
    private final JPasswordField jdbcPassword = new JPasswordField(28);
    private final JPanel dedicatedConnection = new JPanel(new GridBagLayout());
    private final JLabel message = new JLabel(" ");
    private final JButton cancel = new JButton("Cancelar");
    private final JButton submit = new JButton("Adicionar empresa");
    private boolean operationInFlight;

    ConnectorManagerAddCompanyDialog(
            Frame owner,
            ConnectorManagerService service,
            List<ConnectorManagerConfiguredSource> configuredSources,
            Runnable onSuccess) {
        super(owner, "Adicionar empresa ao FINEMP Connector", Dialog.ModalityType.APPLICATION_MODAL);
        if (service == null || configuredSources == null || configuredSources.isEmpty() || onSuccess == null) {
            throw new IllegalArgumentException("Invalid add-company dialog configuration.");
        }
        if (configuredSources.size() >= 8) {
            throw new IllegalArgumentException("Connector source limit reached.");
        }

        this.service = service;
        this.onSuccess = onSuccess;

        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        setLayout(new BorderLayout(12, 12));
        setResizable(false);

        var intro = new JPanel(new BorderLayout());
        intro.setBorder(BorderFactory.createEmptyBorder(14, 16, 0, 16));
        intro.add(new JLabel("<html><b>Adicionar empresa</b></html>"), BorderLayout.NORTH);
        intro.add(new JLabel(
                "<html>Use o ID e a credencial emitidos no FINEMP. Escolha se esta empresa usa uma conexão "
                        + "Firebird já configurada ou outra conexão local.<br>"
                        + "<b>CODIGOEMPRESA e CNPJ vêm da fonte autenticada no FINEMP e não são digitados aqui.</b></html>"),
                BorderLayout.SOUTH);
        add(intro, BorderLayout.NORTH);

        for (var configuredSource : configuredSources) {
            template.addItem(new SourceOption(configuredSource));
        }

        var form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createEmptyBorder(4, 16, 4, 16));
        var constraints = constraints();

        addLabelAndField(
                form,
                constraints,
                "ID da fonte FINEMP",
                sourceId,
                "Copie no Onboarding SaaS → Fonte Questor → Copiar ID da fonte.");

        addLabelAndField(
                form,
                constraints,
                "Conexão Firebird",
                connectionMode,
                "Use conexão existente no cenário comum. Configure nova conexão somente para outra base/servidor Firebird.");

        addLabelAndField(
                form,
                constraints,
                "Fonte modelo",
                template,
                "Fornece o servidor FINEMP, mapeamento de identidade e limites. No modo existente, a conexão Firebird também é reutilizada.");

        credential.setEchoChar('•');
        addLabelAndField(
                form,
                constraints,
                "Credencial do Connector",
                credential,
                "Cole o segredo one-time emitido no FINEMP. Ele não será exibido novamente.");

        configureDedicatedConnectionPanel();
        constraints.gridx = 0;
        constraints.gridwidth = 2;
        constraints.weightx = 1;
        constraints.fill = GridBagConstraints.HORIZONTAL;
        form.add(dedicatedConnection, constraints);
        constraints.gridwidth = 1;
        constraints.gridy++;

        add(form, BorderLayout.CENTER);

        var footer = new JPanel(new BorderLayout());
        footer.setBorder(BorderFactory.createEmptyBorder(0, 16, 14, 16));
        footer.add(message, BorderLayout.CENTER);

        var actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.add(cancel);
        actions.add(submit);
        footer.add(actions, BorderLayout.SOUTH);
        add(footer, BorderLayout.SOUTH);

        cancel.addActionListener(event -> dispose());
        submit.addActionListener(event -> submit());
        connectionMode.addActionListener(event -> updateConnectionMode());

        getRootPane().setDefaultButton(submit);
        updateConnectionMode();
        pack();
        setLocationRelativeTo(owner);
    }

    private void configureDedicatedConnectionPanel() {
        dedicatedConnection.setBorder(BorderFactory.createTitledBorder("Nova conexão Firebird — dados somente locais"));
        var constraints = constraints();

        addLabelAndField(
                dedicatedConnection,
                constraints,
                "Endereço JDBC Firebird",
                jdbcUrl,
                "Ex.: jdbc:firebirdsql://servidor:3050/C:/Dados/base.fdb");

        addLabelAndField(
                dedicatedConnection,
                constraints,
                "Usuário Firebird",
                jdbcUser,
                "Use uma conta destinada à consulta contábil.");

        jdbcPassword.setEchoChar('•');
        addLabelAndField(
                dedicatedConnection,
                constraints,
                "Senha Firebird",
                jdbcPassword,
                "Fica somente no cofre DPAPI deste Windows; não é enviada ao FINEMP.");

        constraints.gridx = 0;
        constraints.gridwidth = 2;
        constraints.weightx = 1;
        constraints.fill = GridBagConstraints.HORIZONTAL;
        dedicatedConnection.add(
                new JLabel(
                        "<html><b>Antes de salvar:</b> o Manager autentica a fonte no FINEMP, abre a conexão em modo "
                                + "somente leitura e confirma a identidade da empresa. Se qualquer validação falhar, "
                                + "a configuração instalada permanece inalterada.</html>"),
                constraints);
    }

    private static GridBagConstraints constraints() {
        var constraints = new GridBagConstraints();
        constraints.gridx = 0;
        constraints.gridy = 0;
        constraints.anchor = GridBagConstraints.WEST;
        constraints.insets = new Insets(6, 0, 2, 12);
        return constraints;
    }

    private void updateConnectionMode() {
        boolean dedicated = connectionMode.getSelectedItem() == ConnectionMode.NEW_CONNECTION;
        dedicatedConnection.setVisible(dedicated);
        if (!dedicated) {
            jdbcUrl.setText("");
            jdbcUser.setText("");
            jdbcPassword.setText("");
        }
        pack();
    }

    @Override
    public void dispose() {
        credential.setText("");
        jdbcPassword.setText("");
        super.dispose();
    }

    private static void addLabelAndField(
            JPanel panel,
            GridBagConstraints constraints,
            String label,
            java.awt.Component field,
            String help) {
        constraints.gridx = 0;
        constraints.weightx = 0;
        constraints.fill = GridBagConstraints.NONE;
        panel.add(new JLabel(label + ":"), constraints);

        constraints.gridx = 1;
        constraints.weightx = 1;
        constraints.fill = GridBagConstraints.HORIZONTAL;
        panel.add(field, constraints);

        constraints.gridy++;
        constraints.gridx = 1;
        constraints.insets = new Insets(0, 0, 8, 0);
        panel.add(new JLabel("<html><span style='color:#666'>" + help + "</span></html>"), constraints);

        constraints.gridy++;
        constraints.insets = new Insets(6, 0, 2, 12);
    }

    private void submit() {
        if (operationInFlight) {
            return;
        }

        var selected = (SourceOption) template.getSelectedItem();
        if (selected == null) {
            message.setText("Selecione uma fonte configurada para usar como modelo.");
            return;
        }

        var mode = (ConnectionMode) connectionMode.getSelectedItem();
        if (mode == null) {
            message.setText("Escolha como esta empresa se conecta ao Firebird.");
            return;
        }

        if (mode == ConnectionMode.EXISTING_CONNECTION) {
            submitExistingConnection(selected);
        } else {
            submitNewConnection(selected);
        }
    }

    private void submitExistingConnection(SourceOption selected) {
        char[] entered = credential.getPassword();
        ConnectorManagerAddProfileRequest request;
        try {
            request = ConnectorManagerAddCompanyRequestFactory.create(
                    sourceId.getText(),
                    selected.sourceId(),
                    entered);
        } catch (IllegalArgumentException invalid) {
            credential.setText("");
            showCommonValidationError(selected);
            return;
        }
        credential.setText("");

        runAdd(
                () -> service.addProfile(request),
                "Validando e adicionando a empresa…");
    }

    private void submitNewConnection(SourceOption selected) {
        char[] enteredCredential = credential.getPassword();
        char[] enteredPassword = jdbcPassword.getPassword();
        ConnectorManagerAddConnectionProfileRequest request;
        try {
            request = ConnectorManagerAddConnectionProfileRequestFactory.create(
                    sourceId.getText(),
                    selected.sourceId(),
                    enteredCredential,
                    jdbcUrl.getText(),
                    jdbcUser.getText(),
                    enteredPassword);
        } catch (IllegalArgumentException invalid) {
            credential.setText("");
            jdbcPassword.setText("");
            if (!looksLikeUuid(sourceId.getText())) {
                message.setText("Informe um ID de fonte FINEMP válido.");
                sourceId.requestFocusInWindow();
            } else if (sourceId.getText().trim().equals(selected.sourceId().toString())) {
                message.setText("A nova fonte deve ser diferente da fonte usada como modelo.");
                sourceId.requestFocusInWindow();
            } else {
                message.setText("Confira a credencial e os dados locais da nova conexão Firebird.");
                jdbcUrl.requestFocusInWindow();
            }
            return;
        }
        credential.setText("");
        jdbcPassword.setText("");

        runAdd(
                () -> service.addConnectionProfile(request),
                "Validando fonte FINEMP, conexão Firebird e identidade da empresa…");
    }

    private void showCommonValidationError(SourceOption selected) {
        if (!looksLikeUuid(sourceId.getText())) {
            message.setText("Informe um ID de fonte FINEMP válido.");
            sourceId.requestFocusInWindow();
        } else if (sourceId.getText().trim().equals(selected.sourceId().toString())) {
            message.setText("A nova fonte deve ser diferente da fonte usada como modelo.");
            sourceId.requestFocusInWindow();
        } else {
            message.setText("A credencial do Connector é inválida. Gere ou copie novamente pelo FINEMP.");
            credential.requestFocusInWindow();
        }
    }

    private void runAdd(
            Supplier<ConnectorManagerAddProfileResult> action,
            String busyMessage) {
        busy(true, busyMessage);
        new SwingWorker<ConnectorManagerAddProfileResult, Void>() {
            @Override
            protected ConnectorManagerAddProfileResult doInBackground() {
                return action.get();
            }

            @Override
            protected void done() {
                try {
                    var result = get();
                    message.setText(result.message());
                    if (result.success()) {
                        dispose();
                        onSuccess.run();
                        return;
                    }
                } catch (Exception unavailable) {
                    message.setText("Não foi possível adicionar a empresa. A configuração anterior foi preservada.");
                } finally {
                    if (isDisplayable()) {
                        busy(false, null);
                    }
                }
            }
        }.execute();
    }

    private static boolean looksLikeUuid(String value) {
        if (value == null) return false;
        try {
            UUID.fromString(value.trim());
            return true;
        } catch (RuntimeException invalid) {
            return false;
        }
    }

    private void busy(boolean busy, String status) {
        operationInFlight = busy;
        sourceId.setEnabled(!busy);
        connectionMode.setEnabled(!busy);
        template.setEnabled(!busy);
        credential.setEnabled(!busy);
        jdbcUrl.setEnabled(!busy);
        jdbcUser.setEnabled(!busy);
        jdbcPassword.setEnabled(!busy);
        cancel.setEnabled(!busy);
        submit.setEnabled(!busy);
        setDefaultCloseOperation(busy
                ? WindowConstants.DO_NOTHING_ON_CLOSE
                : WindowConstants.DISPOSE_ON_CLOSE);
        if (status != null) {
            message.setText(status);
        }
    }

    private enum ConnectionMode {
        EXISTING_CONNECTION("Usar conexão existente"),
        NEW_CONNECTION("Configurar nova conexão Firebird");

        private final String label;

        ConnectionMode(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private record SourceOption(UUID sourceId, String label) {
        SourceOption(ConnectorManagerConfiguredSource source) {
            this(
                    source.sourceId(),
                    source.sourceId() + " · " + source.finempHost());
        }

        @Override
        public String toString() {
            return label;
        }
    }
}
