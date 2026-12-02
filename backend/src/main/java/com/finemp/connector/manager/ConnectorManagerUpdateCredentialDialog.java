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
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.SwingWorker;
import javax.swing.WindowConstants;

final class ConnectorManagerUpdateCredentialDialog extends JDialog {

    private final ConnectorManagerService service;
    private final Runnable onSuccess;
    private final JComboBox<SourceOption> source = new JComboBox<>();
    private final JPasswordField credential = new JPasswordField(43);
    private final JLabel message = new JLabel(" ");
    private final JButton cancel = new JButton("Cancelar");
    private final JButton submit = new JButton("Atualizar credencial");
    private boolean operationInFlight;

    ConnectorManagerUpdateCredentialDialog(
            Frame owner,
            ConnectorManagerService service,
            List<ConnectorManagerConfiguredSource> configuredSources,
            Runnable onSuccess) {
        super(owner, "Atualizar credencial do FINEMP Connector", Dialog.ModalityType.APPLICATION_MODAL);
        if (service == null || configuredSources == null || configuredSources.isEmpty() || onSuccess == null) {
            throw new IllegalArgumentException("Invalid credential-update dialog configuration.");
        }

        this.service = service;
        this.onSuccess = onSuccess;

        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        setLayout(new BorderLayout(12, 12));
        setResizable(false);

        var intro = new JPanel(new BorderLayout());
        intro.setBorder(BorderFactory.createEmptyBorder(14, 16, 0, 16));
        intro.add(new JLabel("<html><b>Atualizar credencial</b></html>"), BorderLayout.NORTH);
        intro.add(new JLabel(
                "<html>Use esta ação depois de <b>Rotacionar</b> a credencial no FINEMP. "
                        + "Ela troca somente a autenticação desta fonte.<br>"
                        + "<b>Conexão Firebird, código Questor e demais fontes não são alterados.</b></html>"),
                BorderLayout.SOUTH);
        add(intro, BorderLayout.NORTH);

        for (var configuredSource : configuredSources) {
            source.addItem(new SourceOption(configuredSource));
        }
        source.setSelectedIndex(-1);

        var form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createEmptyBorder(4, 16, 4, 16));
        var constraints = new GridBagConstraints();
        constraints.gridx = 0;
        constraints.gridy = 0;
        constraints.anchor = GridBagConstraints.WEST;
        constraints.insets = new Insets(6, 0, 2, 12);

        addLabelAndField(
                form,
                constraints,
                "Fonte configurada",
                source,
                "Escolha a mesma fonte cuja credencial foi rotacionada no FINEMP.");

        credential.setEchoChar('•');
        addLabelAndField(
                form,
                constraints,
                "Nova credencial do Connector",
                credential,
                "Cole o novo segredo one-time exibido após Rotacionar no FINEMP.");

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

        getRootPane().setDefaultButton(submit);
        pack();
        setLocationRelativeTo(owner);
    }

    @Override
    public void dispose() {
        credential.setText("");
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

        var selected = (SourceOption) source.getSelectedItem();
        if (selected == null) {
            message.setText("Selecione a fonte cuja credencial foi rotacionada.");
            return;
        }

        char[] entered = credential.getPassword();
        ConnectorManagerCredentialUpdateRequest request;
        try {
            request = ConnectorManagerUpdateCredentialRequestFactory.create(
                    selected.sourceId(),
                    entered);
        } catch (IllegalArgumentException invalid) {
            credential.setText("");
            message.setText("A nova credencial é inválida. Copie novamente o segredo exibido pelo FINEMP.");
            credential.requestFocusInWindow();
            return;
        }
        credential.setText("");

        busy(true, "Validando e atualizando a credencial…");
        new SwingWorker<ConnectorManagerCredentialUpdateResult, Void>() {
            @Override
            protected ConnectorManagerCredentialUpdateResult doInBackground() {
                return service.updateCredential(request);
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
                    message.setText("Não foi possível atualizar a credencial. O cofre anterior foi preservado.");
                } finally {
                    if (isDisplayable()) {
                        busy(false, null);
                    }
                }
            }
        }.execute();
    }

    private void busy(boolean busy, String status) {
        operationInFlight = busy;
        source.setEnabled(!busy);
        credential.setEnabled(!busy);
        cancel.setEnabled(!busy);
        submit.setEnabled(!busy);
        setDefaultCloseOperation(busy
                ? WindowConstants.DO_NOTHING_ON_CLOSE
                : WindowConstants.DISPOSE_ON_CLOSE);
        if (status != null) {
            message.setText(status);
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
