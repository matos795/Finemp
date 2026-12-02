package com.finemp.connector.manager;

import java.awt.FlowLayout;
import java.awt.GridLayout;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;

final class ConnectorManagerFooter extends JPanel {

    ConnectorManagerFooter(
            JButton refresh,
            JButton validate,
            JButton install,
            JButton update,
            JButton start,
            JButton stop,
            JButton restart,
            JButton openLogs,
            JButton uninstall,
            JLabel message) {
        setLayout(new GridLayout(0, 1, 0, 4));
        setBorder(BorderFactory.createEmptyBorder(0, 16, 16, 16));

        var generalActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        generalActions.add(refresh);
        generalActions.add(validate);
        generalActions.add(install);
        generalActions.add(update);

        var lifecycleActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        lifecycleActions.add(start);
        lifecycleActions.add(stop);
        lifecycleActions.add(restart);

        var maintenanceActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        maintenanceActions.add(openLogs);
        maintenanceActions.add(uninstall);

        var feedback = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        feedback.add(message);

        add(generalActions);
        add(lifecycleActions);
        add(maintenanceActions);
        add(feedback);
    }
}
