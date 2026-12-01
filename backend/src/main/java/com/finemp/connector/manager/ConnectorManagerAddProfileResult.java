package com.finemp.connector.manager;

record ConnectorManagerAddProfileResult(
        boolean success,
        String message,
        ConnectorManagerStatus status) {

    ConnectorManagerAddProfileResult {
        if (message == null || message.isBlank() || status == null) {
            throw new IllegalArgumentException("Invalid add-profile result.");
        }
    }
}
