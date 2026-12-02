package com.finemp.connector.manager;

record ConnectorManagerControlAvailability(
        boolean installVisible,
        boolean installEnabled,
        boolean updateVisible,
        boolean updateEnabled,
        boolean controlsVisible,
        boolean startEnabled,
        boolean stopEnabled,
        boolean restartEnabled,
        boolean uninstallEnabled) {

    static ConnectorManagerControlAvailability forStatus(ConnectorManagerStatus status) {
        if (status == null) {
            return new ConnectorManagerControlAvailability(
                    false, false, false, false, false, false, false, false, false);
        }

        if (status.state() == ConnectorManagerStatus.State.NOT_INSTALLED
                || status.state() == ConnectorManagerStatus.State.INSTALLATION_INCOMPLETE) {
            return new ConnectorManagerControlAvailability(
                    true, true, false, false, false, false, false, false, false);
        }

        return switch (status.state()) {
            case RUNNING -> new ConnectorManagerControlAvailability(
                    false, false, true, true, true, false, true, true, true);
            case STOPPED, FAILED -> new ConnectorManagerControlAvailability(
                    false, false, true, true, true, true, false, true, true);
            case STATUS_UNAVAILABLE -> new ConnectorManagerControlAvailability(
                    false, false, true, false, true, false, false, false, false);
            case UNKNOWN -> new ConnectorManagerControlAvailability(
                    false, false, true, false, true, false, false, true, false);
            case NOT_INSTALLED, INSTALLATION_INCOMPLETE ->
                    new ConnectorManagerControlAvailability(
                            true, true, false, false, false, false, false, false, false);
        };
    }
}
