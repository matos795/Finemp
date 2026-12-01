package com.finemp.connector.manager;

import java.util.List;

record ConnectorManagerConfiguredSources(
        boolean available,
        List<ConnectorManagerConfiguredSource> sources,
        String message) {

    ConnectorManagerConfiguredSources {
        sources = sources == null ? List.of() : List.copyOf(sources);
        if (available && !sources.isEmpty() && (message == null || message.isBlank())) {
            message = "Fontes locais carregadas.";
        }
        if (!available) {
            sources = List.of();
            message = "Não foi possível ler as fontes configuradas.";
        }
    }

    static ConnectorManagerConfiguredSources unavailable() {
        return new ConnectorManagerConfiguredSources(false, List.of(), null);
    }
}
