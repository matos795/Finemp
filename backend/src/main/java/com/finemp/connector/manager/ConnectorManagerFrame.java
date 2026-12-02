package com.finemp.connector.manager;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Font;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.WindowConstants;

final class ConnectorManagerFrame extends JFrame {
    private final ConnectorManagerService service;
    private final JLabel stateValue = new JLabel("Carregando…");
    private final JLabel lastRunValue = new JLabel("—");
    private final JLabel lastResultValue = new JLabel("—");
    private final JLabel sourcesValue = new JLabel("—");
    private final JLabel javaPathValue = new JLabel("—");
    private final JLabel jarHashValue = new JLabel("—");
    private final JLabel logsPathValue = new JLabel("—");
    private final JLabel lastLogValue = new JLabel("—");
    private final JLabel message = new JLabel(" ");
    private final JButton refresh = new JButton("Atualizar status");
    private final JButton validate = new JButton("Validar configuração");
    private final JButton install = new JButton("Instalar runtime");
    private final JButton update = new JButton("Atualizar runtime");
    private final JButton start = new JButton("Iniciar");
    private final JButton stop = new JButton("Parar");
    private final JButton restart = new JButton("Reiniciar");
    private final JButton openLogs = new JButton("Abrir logs");
    private final JButton uninstall = new JButton("Desinstalar runtime");
    private final JButton addCompany = new JButton("Adicionar empresa");
    private final JButton updateCredential = new JButton("Atualizar credencial");
    private final JButton sourcesDetails = new JButton("Ver fontes");
    private ConnectorManagerStatus lastStatus;
    private ConnectorManagerConfiguredSources lastSources = ConnectorManagerConfiguredSources.unavailable();
    private ConnectorManagerRuntimeDiagnostics lastDiagnostics = ConnectorManagerRuntimeDiagnostics.unavailable();
    private boolean lifecycleInFlight;

    ConnectorManagerFrame(ConnectorManagerService service) {
        super("FINEMP Connector Manager");
        this.service = service;

        setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
        setSize(860, 520);
        setLocationByPlatform(true);
        setLayout(new BorderLayout(12, 12));

        var title = new JLabel("FINEMP Connector Manager");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 20f));

        var header = new JPanel(new BorderLayout());
        header.setBorder(BorderFactory.createEmptyBorder(16, 16, 0, 16));
        header.add(title, BorderLayout.NORTH);
        header.add(new JLabel("Administra o runtime local; fechar esta janela não interrompe o Connector."),
                BorderLayout.SOUTH);
        add(header, BorderLayout.NORTH);

        var status = new JPanel();
        status.setLayout(new javax.swing.BoxLayout(status, javax.swing.BoxLayout.Y_AXIS));
        status.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createTitledBorder("Estado local"),
                BorderFactory.createEmptyBorder(8, 12, 8, 12)));
        status.add(row("Runtime", stateValue));
        status.add(row("Última execução", lastRunValue));
        status.add(row("Último resultado", lastResultValue));
        var sourcesRow = row("Fontes configuradas", sourcesValue);
        addCompany.setEnabled(false);
        updateCredential.setEnabled(false);
        sourcesDetails.setEnabled(false);
        sourcesRow.add(addCompany);
        sourcesRow.add(updateCredential);
        sourcesRow.add(sourcesDetails);
        status.add(sourcesRow);
        status.add(row("Diretório", new JLabel(service.runtimeRoot().toString())));
        status.add(row("Java 21", javaPathValue));
        jarHashValue.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));
        status.add(row("SHA-256 do Connector", jarHashValue));
        status.add(row("Logs", logsPathValue));
        status.add(row("Último log", lastLogValue));
        add(status, BorderLayout.CENTER);

        addCompany.addActionListener(event -> showAddCompanyDialog());
        updateCredential.addActionListener(event -> showUpdateCredentialDialog());
        sourcesDetails.addActionListener(event -> showConfiguredSources());
        refresh.addActionListener(event -> refreshStatus());
        validate.addActionListener(event -> validateConfiguration());
        install.addActionListener(event -> installRuntime());
        update.addActionListener(event -> updateRuntime());
        start.addActionListener(event -> runLifecycle(ConnectorManagerLifecycleAction.START));
        stop.addActionListener(event -> {
            if (confirmLifecycle("Parar o FINEMP Connector?")) {
                runLifecycle(ConnectorManagerLifecycleAction.STOP);
            }
        });
        restart.addActionListener(event -> {
            if (confirmLifecycle("Reiniciar o FINEMP Connector?")) {
                runLifecycle(ConnectorManagerLifecycleAction.RESTART);
            }
        });
        openLogs.addActionListener(event -> openLogs());
        uninstall.addActionListener(event -> {
            if (confirmLifecycle(
                    "<html>Desinstalar o runtime do FINEMP Connector?<br><br>"
                            + "A tarefa agendada será removida, mas configuração, secrets DPAPI e logs locais "
                            + "serão preservados para rollback/auditoria.</html>")) {
                runLifecycle(ConnectorManagerLifecycleAction.UNINSTALL);
            }
        });
        add(new ConnectorManagerFooter(
                refresh,
                validate,
                install,
                update,
                start,
                stop,
                restart,
                openLogs,
                uninstall,
                message), BorderLayout.SOUTH);

        applyControlAvailability();
        refreshStatus();
    }

    private static JPanel row(String label, JLabel value) {
        var row = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        var key = new JLabel(label + ":");
        key.setFont(key.getFont().deriveFont(Font.BOLD));
        row.add(key);
        row.add(value);
        return row;
    }

    private void refreshStatus() {
        busy(true, "Consultando o runtime…");
        new SwingWorker<RefreshSnapshot, Void>() {
            @Override
            protected RefreshSnapshot doInBackground() {
                return new RefreshSnapshot(
                        service.status(),
                        service.configuredSources(),
                        service.runtimeDiagnostics());
            }

            @Override
            protected void done() {
                try {
                    var snapshot = get();
                    applyStatus(snapshot.status());
                    applyConfiguredSources(snapshot.sources());
                    applyDiagnostics(snapshot.diagnostics());
                    message.setText(switch (lastStatus.state()) {
                        case STATUS_UNAVAILABLE -> "Abra o Manager como administrador para consultar o runtime.";
                        case INSTALLATION_INCOMPLETE -> "A instalação não foi concluída. Revise os arquivos e tente novamente.";
                        default -> "Status atualizado.";
                    });
                } catch (Exception unavailable) {
                    lastStatus = null;
                    lastSources = ConnectorManagerConfiguredSources.unavailable();
                    lastDiagnostics = ConnectorManagerRuntimeDiagnostics.unavailable();
                    stateValue.setText("Indisponível");
                    applyConfiguredSources(lastSources);
                    applyDiagnostics(lastDiagnostics);
                    message.setText("Não foi possível consultar o runtime local.");
                } finally {
                    busy(false, null);
                }
            }
        }.execute();
    }

    private void runLifecycle(ConnectorManagerLifecycleAction action) {
        if (lifecycleInFlight) {
            return;
        }

        lifecycleInFlight = true;
        busy(true, switch (action) {
            case START -> "Iniciando o Connector…";
            case STOP -> "Parando o Connector…";
            case RESTART -> "Reiniciando o Connector…";
            case UNINSTALL -> "Desinstalando o runtime…";
        });

        new SwingWorker<ConnectorManagerLifecycleResult, Void>() {
            @Override
            protected ConnectorManagerLifecycleResult doInBackground() {
                return service.changeRuntimeState(action);
            }

            @Override
            protected void done() {
                try {
                    var result = get();
                    applyStatus(result.status());
                    applyConfiguredSources(lastSources);
                    message.setText(result.message());
                } catch (Exception unavailable) {
                    lastStatus = null;
                    stateValue.setText("Indisponível");
                    message.setText("Não foi possível alterar o estado do Connector.");
                } finally {
                    lifecycleInFlight = false;
                    busy(false, null);
                }
            }
        }.execute();
    }

    private void installRuntime() {
        var java = chooseFile("Selecione o Java 21 (java.exe)");
        if (java == null) return;
        var jar = chooseFile("Selecione o Connector JAR");
        if (jar == null) return;
        var config = chooseFile("Selecione o connector.properties");
        if (config == null) return;

        int confirmation = JOptionPane.showConfirmDialog(
                this,
                "O Windows abrirá um PowerShell elevado. A senha da conta Windows será solicitada somente nessa janela segura.",
                "Instalar FINEMP Connector",
                JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.INFORMATION_MESSAGE);
        if (confirmation != JOptionPane.OK_OPTION) {
            return;
        }

        busy(true, "Validando arquivos antes da instalação…");
        var request = new ConnectorManagerInstallRequest(java, jar, config);
        new SwingWorker<InstallSnapshot, Void>() {
            @Override
            protected InstallSnapshot doInBackground() {
                var result = service.installRuntime(request);
                return new InstallSnapshot(
                        result,
                        result.success()
                                ? service.runtimeDiagnostics()
                                : ConnectorManagerRuntimeDiagnostics.unavailable());
            }

            @Override
            protected void done() {
                try {
                    var snapshot = get();
                    applyStatus(snapshot.result().status());
                    if (snapshot.result().success()) {
                        applyDiagnostics(snapshot.diagnostics());
                    }
                    message.setText(snapshot.result().message());
                } catch (Exception unavailable) {
                    message.setText("Não foi possível concluir a instalação do Connector.");
                } finally {
                    busy(false, null);
                }
            }
        }.execute();
    }

    private void updateRuntime() {
        var jar = chooseFile("Selecione o novo Connector JAR");
        if (jar == null) return;

        int confirmation = JOptionPane.showConfirmDialog(
                this,
                "O Windows abrirá um PowerShell elevado para atualizar somente o binário do Connector. Configuração e secrets locais serão preservados.",
                "Atualizar FINEMP Connector",
                JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.WARNING_MESSAGE);
        if (confirmation != JOptionPane.OK_OPTION) {
            return;
        }

        busy(true, "Validando e atualizando o runtime…");
        var request = new ConnectorManagerUpdateRequest(jar);
        new SwingWorker<UpdateSnapshot, Void>() {
            @Override
            protected UpdateSnapshot doInBackground() {
                var result = service.updateRuntime(request);
                return new UpdateSnapshot(
                        result,
                        result.success()
                                ? service.runtimeDiagnostics()
                                : lastDiagnostics);
            }

            @Override
            protected void done() {
                try {
                    var snapshot = get();
                    applyStatus(snapshot.result().status());
                    if (snapshot.result().success()) {
                        applyDiagnostics(snapshot.diagnostics());
                    }
                    message.setText(snapshot.result().message());
                } catch (Exception unavailable) {
                    message.setText("Não foi possível concluir a atualização do Connector.");
                } finally {
                    busy(false, null);
                }
            }
        }.execute();
    }

    private java.nio.file.Path chooseFile(String title) {
        var chooser = new JFileChooser();
        chooser.setDialogTitle(title);
        chooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            return null;
        }
        return chooser.getSelectedFile().toPath().toAbsolutePath().normalize();
    }

    private boolean confirmLifecycle(String question) {
        return JOptionPane.showConfirmDialog(
                this,
                question,
                "FINEMP Connector Manager",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE) == JOptionPane.YES_OPTION;
    }

    private void validateConfiguration() {
        busy(true, "Validando a configuração…");
        new SwingWorker<ConnectorManagerActionResult, Void>() {
            @Override
            protected ConnectorManagerActionResult doInBackground() {
                return service.validateInstalledConfiguration();
            }

            @Override
            protected void done() {
                try {
                    message.setText(get().message());
                } catch (Exception unavailable) {
                    message.setText("Não foi possível validar a configuração instalada do Connector.");
                } finally {
                    busy(false, null);
                }
            }
        }.execute();
    }

    private void showAddCompanyDialog() {
        if (!lastSources.available() || lastSources.sources().isEmpty()) {
            message.setText("Configure a primeira fonte durante a instalação antes de adicionar outra empresa.");
            return;
        }
        if (lastSources.sources().size() >= 8) {
            message.setText("Este Connector já atingiu o limite de 8 fontes configuradas.");
            return;
        }

        new ConnectorManagerAddCompanyDialog(
                this,
                service,
                lastSources.sources(),
                this::refreshStatus)
                .setVisible(true);
    }

    private void showUpdateCredentialDialog() {
        if (!lastSources.available() || lastSources.sources().isEmpty()) {
            message.setText("Nenhuma fonte configurada está disponível para atualizar a credencial.");
            return;
        }

        new ConnectorManagerUpdateCredentialDialog(
                this,
                service,
                lastSources.sources(),
                this::refreshStatus)
                .setVisible(true);
    }

    private void showConfiguredSources() {
        if (!lastSources.available() || lastSources.sources().isEmpty()) {
            return;
        }

        var text = new StringBuilder();
        int index = 1;
        for (var source : lastSources.sources()) {
            text.append("Fonte ").append(index++).append('\n')
                    .append("ID da fonte FINEMP: ").append(source.sourceId()).append('\n')
                    .append("FINEMP: ").append(source.finempHost()).append("\n\n");
        }

        var area = new JTextArea(text.toString().trim());
        area.setEditable(false);
        area.setLineWrap(false);
        area.setRows(Math.min(12, Math.max(4, lastSources.sources().size() * 3)));
        area.setColumns(52);
        area.setCaretPosition(0);

        JOptionPane.showMessageDialog(
                this,
                new JScrollPane(area),
                "Fontes configuradas",
                JOptionPane.INFORMATION_MESSAGE);
    }

    private void applyConfiguredSources(ConnectorManagerConfiguredSources sources) {
        lastSources = sources == null ? ConnectorManagerConfiguredSources.unavailable() : sources;
        if (!lastSources.available()) {
            sourcesValue.setText("Indisponível");
            addCompany.setEnabled(false);
            addCompany.setToolTipText("A configuração local precisa estar disponível.");
            updateCredential.setEnabled(false);
            updateCredential.setToolTipText("A configuração local precisa estar disponível.");
            sourcesDetails.setEnabled(false);
            return;
        }

        int count = lastSources.sources().size();
        boolean sourceManagement = runtimeAllowsSourceManagement();
        sourcesValue.setText(count >= 8
                ? count + " fontes (limite)"
                : count == 1 ? "1 fonte" : count + " fontes");
        sourcesDetails.setEnabled(count > 0 && !lifecycleInFlight);
        updateCredential.setEnabled(count > 0 && sourceManagement && !lifecycleInFlight);
        updateCredential.setToolTipText(count == 0
                ? "Nenhuma fonte configurada."
                : sourceManagement
                        ? "Substituir a credencial FINEMP de uma fonte após usar Rotacionar no SaaS."
                        : "Instale ou recupere o runtime antes de atualizar credenciais.");
        addCompany.setEnabled(count > 0 && count < 8 && sourceManagement && !lifecycleInFlight);
        addCompany.setToolTipText(count >= 8
                ? "Limite de 8 fontes configuradas atingido."
                : count == 0
                        ? "Configure a primeira fonte durante a instalação."
                        : sourceManagement
                                ? "Adicionar outra empresa usando uma conexão existente ou uma nova conexão Firebird local."
                                : "Instale ou recupere o runtime antes de adicionar outra empresa.");
    }

    private void applyStatus(ConnectorManagerStatus status) {
        lastStatus = status;
        stateValue.setText(switch (status.state()) {
            case NOT_INSTALLED -> "Não instalado";
            case INSTALLATION_INCOMPLETE -> "Instalação incompleta";
            case RUNNING -> "Executando";
            case STOPPED -> "Parado";
            case FAILED -> "Falhou";
            case STATUS_UNAVAILABLE -> "Permissão necessária / status indisponível";
            case UNKNOWN -> "Indeterminado";
        });
        lastRunValue.setText(status.lastRunTime() == null ? "—" : status.lastRunTime());
        lastResultValue.setText(status.lastTaskResult() == null ? "—" : status.lastTaskResult().toString());
        applyControlAvailability();
        applyConfiguredSources(lastSources);
    }

    private void applyControlAvailability() {
        var controls = ConnectorManagerControlAvailability.forStatus(lastStatus);
        install.setVisible(controls.installVisible());
        install.setEnabled(controls.installEnabled());
        update.setVisible(controls.updateVisible());
        update.setEnabled(controls.updateEnabled());
        start.setVisible(controls.controlsVisible());
        stop.setVisible(controls.controlsVisible());
        restart.setVisible(controls.controlsVisible());
        uninstall.setVisible(controls.controlsVisible());
        start.setEnabled(controls.startEnabled());
        stop.setEnabled(controls.stopEnabled());
        restart.setEnabled(controls.restartEnabled());
        uninstall.setEnabled(controls.uninstallEnabled());
        validate.setEnabled(lastStatus != null
                && lastStatus.state() != ConnectorManagerStatus.State.NOT_INSTALLED
                && lastStatus.state() != ConnectorManagerStatus.State.INSTALLATION_INCOMPLETE);
        openLogs.setEnabled(lastDiagnostics.available() && !lifecycleInFlight);
    }

    private void busy(boolean busy, String text) {
        refresh.setEnabled(!busy);
        validate.setEnabled(!busy);
        boolean sourceManagement = runtimeAllowsSourceManagement();
        sourcesDetails.setEnabled(!busy && lastSources.available() && !lastSources.sources().isEmpty());
        updateCredential.setEnabled(
                !busy && sourceManagement && lastSources.available() && !lastSources.sources().isEmpty());
        addCompany.setEnabled(
                !busy
                        && sourceManagement
                        && lastSources.available()
                        && !lastSources.sources().isEmpty()
                        && lastSources.sources().size() < 8);
        openLogs.setEnabled(!busy && lastDiagnostics.available());
        var controls = ConnectorManagerControlAvailability.forStatus(lastStatus);
        install.setEnabled(!busy && controls.installEnabled());
        update.setEnabled(!busy && controls.updateEnabled());
        validate.setEnabled(!busy
                && lastStatus != null
                && lastStatus.state() != ConnectorManagerStatus.State.NOT_INSTALLED
                && lastStatus.state() != ConnectorManagerStatus.State.INSTALLATION_INCOMPLETE);
        uninstall.setEnabled(!busy && controls.uninstallEnabled());
        if (busy) {
            start.setEnabled(false);
            stop.setEnabled(false);
            restart.setEnabled(false);
            uninstall.setEnabled(false);
        } else {
            applyControlAvailability();
            applyConfiguredSources(lastSources);
        }
        if (text != null) {
            message.setText(text);
        }
    }

    private void applyDiagnostics(ConnectorManagerRuntimeDiagnostics diagnostics) {
        lastDiagnostics = diagnostics == null
                ? ConnectorManagerRuntimeDiagnostics.unavailable()
                : diagnostics;
        if (!lastDiagnostics.available()) {
            javaPathValue.setText("—");
            jarHashValue.setText("—");
            jarHashValue.setToolTipText(null);
            logsPathValue.setText("—");
            lastLogValue.setText("—");
            openLogs.setEnabled(false);
            return;
        }

        javaPathValue.setText(lastDiagnostics.javaExePath().toString());
        jarHashValue.setText(lastDiagnostics.connectorJarSha256());
        jarHashValue.setToolTipText(lastDiagnostics.connectorJarSha256());
        logsPathValue.setText(lastDiagnostics.logDirectory().toString());
        lastLogValue.setText(lastDiagnostics.logSummary().displayText());
        openLogs.setEnabled(!lifecycleInFlight);
    }

    private void openLogs() {
        if (!lastDiagnostics.available()) {
            message.setText("O diretório local de logs não está disponível.");
            return;
        }

        var logs = new ConnectorManagerLogViewer().read(lastDiagnostics.logDirectory());
        if (logs.isEmpty()) {
            message.setText("Nenhum log do Connector está disponível.");
            return;
        }

        var selector = new JComboBox<>(logs.stream()
                .map(ConnectorManagerLogViewer.LogFile::name)
                .toArray(String[]::new));
        var area = new JTextArea(logs.getFirst().content(), 24, 88);
        area.setEditable(false);
        area.setLineWrap(false);
        area.setCaretPosition(0);

        selector.addActionListener(event -> {
            int index = selector.getSelectedIndex();
            if (index >= 0 && index < logs.size()) {
                area.setText(logs.get(index).content());
                area.setCaretPosition(0);
            }
        });

        var viewer = new JPanel(new BorderLayout(8, 8));
        viewer.add(selector, BorderLayout.NORTH);
        viewer.add(new JScrollPane(area), BorderLayout.CENTER);

        JOptionPane.showMessageDialog(
                this,
                viewer,
                "Logs do FINEMP Connector",
                JOptionPane.INFORMATION_MESSAGE);
        message.setText("Logs exibidos no Manager.");
    }

    private boolean runtimeAllowsSourceManagement() {
        if (lastStatus == null) {
            return false;
        }
        return switch (lastStatus.state()) {
            case RUNNING, STOPPED, FAILED -> true;
            case NOT_INSTALLED, INSTALLATION_INCOMPLETE, STATUS_UNAVAILABLE, UNKNOWN -> false;
        };
    }

    private record InstallSnapshot(
            ConnectorManagerInstallResult result,
            ConnectorManagerRuntimeDiagnostics diagnostics) {
    }

    private record UpdateSnapshot(
            ConnectorManagerUpdateResult result,
            ConnectorManagerRuntimeDiagnostics diagnostics) {
    }

    private record RefreshSnapshot(
            ConnectorManagerStatus status,
            ConnectorManagerConfiguredSources sources,
            ConnectorManagerRuntimeDiagnostics diagnostics) {
    }
}
