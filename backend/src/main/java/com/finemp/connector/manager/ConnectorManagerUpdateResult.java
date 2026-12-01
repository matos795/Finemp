package com.finemp.connector.manager;

record ConnectorManagerUpdateResult(
        boolean success,
        String message,
        ConnectorManagerStatus status) {}
