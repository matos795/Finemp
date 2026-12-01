package com.finemp.connector.manager;

record ConnectorManagerInstallResult(
        boolean success,
        String message,
        ConnectorManagerStatus status) {
}
