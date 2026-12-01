package com.finemp.connector.manager;

record ConnectorManagerCredentialUpdateResult(
        boolean success,
        String message,
        ConnectorManagerStatus status) {

    ConnectorManagerCredentialUpdateResult {
        if (message == null || message.isBlank() || status == null) {
            throw new IllegalArgumentException("Invalid credential-update result.");
        }
    }
}
