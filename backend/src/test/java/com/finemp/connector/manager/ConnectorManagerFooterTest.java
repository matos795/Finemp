package com.finemp.connector.manager;

import static org.assertj.core.api.Assertions.*;

import java.awt.Container;
import javax.swing.JButton;
import javax.swing.JLabel;
import org.junit.jupiter.api.Test;

class ConnectorManagerFooterTest {

    @Test
    void defaultManagerWidthKeepsLifecycleMaintenanceAndFeedbackInsideDedicatedRows() {
        var refresh = new JButton("Atualizar status");
        var validate = new JButton("Validar configuração");
        var install = new JButton("Instalar runtime");
        var update = new JButton("Atualizar runtime");
        var start = new JButton("Iniciar");
        var stop = new JButton("Parar");
        var restart = new JButton("Reiniciar");
        var openLogs = new JButton("Abrir logs");
        var uninstall = new JButton("Desinstalar runtime");
        var message = new JLabel("Mensagem de resultado da operação");

        var footer = new ConnectorManagerFooter(
                refresh,
                validate,
                install,
                update,
                start,
                stop,
                restart,
                openLogs,
                uninstall,
                message);
        var preferred = footer.getPreferredSize();
        footer.setSize(588, preferred.height);
        footer.doLayout();

        for (var component : footer.getComponents()) {
            assertThat(component.getY()).isGreaterThanOrEqualTo(0);
            assertThat(component.getY() + component.getHeight()).isLessThanOrEqualTo(footer.getHeight());
            if (component instanceof Container container) {
                container.doLayout();
            }
        }

        assertThat(refresh.getParent()).isSameAs(install.getParent());
        assertThat(update.getParent()).isSameAs(install.getParent());
        assertThat(refresh.getParent()).isNotSameAs(start.getParent());
        assertThat(restart.getParent()).isSameAs(start.getParent());
        assertThat(openLogs.getParent()).isSameAs(uninstall.getParent());
        assertThat(openLogs.getParent()).isNotSameAs(start.getParent());
        assertThat(message.getParent()).isNotSameAs(uninstall.getParent());
        assertThat(restart.getX() + restart.getWidth()).isLessThanOrEqualTo(restart.getParent().getWidth());
        assertThat(uninstall.getX() + uninstall.getWidth()).isLessThanOrEqualTo(uninstall.getParent().getWidth());
        assertThat(message.getY() + message.getHeight()).isLessThanOrEqualTo(message.getParent().getHeight());
        assertThat(footer.getPreferredSize().height)
                .isGreaterThan(refresh.getParent().getPreferredSize().height * 3);
    }
}
