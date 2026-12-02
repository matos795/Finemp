package com.finemp.connector.manager;

record ConnectorManagerLogSummary(
        boolean available,
        State state,
        String observedAt,
        Integer exitCode,
        String logFileName) {

    enum State {
        STARTED,
        EXITED,
        RUNTIME_FAILED
    }

    static ConnectorManagerLogSummary unavailable() {
        return new ConnectorManagerLogSummary(false, null, null, null, null);
    }

    String displayText() {
        if (!available || state == null || observedAt == null) {
            return "—";
        }
        return switch (state) {
            case STARTED -> "Runtime iniciado em " + observedAt;
            case EXITED -> exitCode != null && exitCode == 0
                    ? "Runtime encerrado normalmente em " + observedAt
                    : "Runtime encerrou com código " + exitCode + " em " + observedAt;
            case RUNTIME_FAILED -> "Falha local do runtime em " + observedAt;
        };
    }

    @Override
    public String toString() {
        return "ConnectorManagerLogSummary[available=" + available
                + ", state=" + state
                + ", exitCode=" + exitCode
                + "]";
    }
}
