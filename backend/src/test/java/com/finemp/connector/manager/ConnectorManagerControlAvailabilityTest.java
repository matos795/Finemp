package com.finemp.connector.manager;

import static org.assertj.core.api.Assertions.*;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class ConnectorManagerControlAvailabilityTest {

    @Test
    void runningRuntimeAllowsStopAndRestartButNotStart() {
        var controls = ConnectorManagerControlAvailability.forStatus(status(ConnectorManagerStatus.State.RUNNING));

        assertThat(controls.installVisible()).isFalse();
        assertThat(controls.updateVisible()).isTrue();
        assertThat(controls.updateEnabled()).isTrue();
        assertThat(controls.controlsVisible()).isTrue();
        assertThat(controls.startEnabled()).isFalse();
        assertThat(controls.stopEnabled()).isTrue();
        assertThat(controls.restartEnabled()).isTrue();
        assertThat(controls.uninstallEnabled()).isTrue();
    }

    @Test
    void stoppedOrFailedRuntimeAllowsStartAndRestartButNotStop() {
        for (var state : new ConnectorManagerStatus.State[] {
                ConnectorManagerStatus.State.STOPPED,
                ConnectorManagerStatus.State.FAILED
        }) {
            var controls = ConnectorManagerControlAvailability.forStatus(status(state));

            assertThat(controls.controlsVisible()).isTrue();
            assertThat(controls.startEnabled()).isTrue();
            assertThat(controls.stopEnabled()).isFalse();
            assertThat(controls.restartEnabled()).isTrue();
            assertThat(controls.uninstallEnabled()).isTrue();
        }
    }

    @Test
    void unknownRuntimeOnlyAllowsExplicitRecoveryByRestart() {
        var controls = ConnectorManagerControlAvailability.forStatus(
                status(ConnectorManagerStatus.State.UNKNOWN));

        assertThat(controls.controlsVisible()).isTrue();
        assertThat(controls.startEnabled()).isFalse();
        assertThat(controls.stopEnabled()).isFalse();
        assertThat(controls.restartEnabled()).isTrue();
        assertThat(controls.uninstallEnabled()).isFalse();
    }

    @Test
    void unavailableRuntimeStatusKeepsControlsVisibleButDisabled() {
        var controls = ConnectorManagerControlAvailability.forStatus(
                status(ConnectorManagerStatus.State.STATUS_UNAVAILABLE));

        assertThat(controls.controlsVisible()).isTrue();
        assertThat(controls.startEnabled()).isFalse();
        assertThat(controls.stopEnabled()).isFalse();
        assertThat(controls.restartEnabled()).isFalse();
        assertThat(controls.uninstallEnabled()).isFalse();
    }

    @Test
    void incompleteInstallationOffersRetryAndNoLifecycleActions() {
        var controls = ConnectorManagerControlAvailability.forStatus(
                status(ConnectorManagerStatus.State.INSTALLATION_INCOMPLETE));

        assertThat(controls.installVisible()).isTrue();
        assertThat(controls.installEnabled()).isTrue();
        assertThat(controls.updateVisible()).isFalse();
        assertThat(controls.updateEnabled()).isFalse();
        assertThat(controls.controlsVisible()).isFalse();
        assertThat(controls.startEnabled()).isFalse();
        assertThat(controls.stopEnabled()).isFalse();
        assertThat(controls.restartEnabled()).isFalse();
        assertThat(controls.uninstallEnabled()).isFalse();
    }

    @Test
    void notInstalledRuntimeOffersNoLifecycleControl() {
        var controls = ConnectorManagerControlAvailability.forStatus(
                status(ConnectorManagerStatus.State.NOT_INSTALLED));

        assertThat(controls.installVisible()).isTrue();
        assertThat(controls.installEnabled()).isTrue();
        assertThat(controls.controlsVisible()).isFalse();
        assertThat(controls.startEnabled()).isFalse();
        assertThat(controls.stopEnabled()).isFalse();
        assertThat(controls.restartEnabled()).isFalse();
        assertThat(controls.uninstallEnabled()).isFalse();
    }

    private static ConnectorManagerStatus status(ConnectorManagerStatus.State state) {
        return new ConnectorManagerStatus(state, null, null, Path.of("."));
    }
}
