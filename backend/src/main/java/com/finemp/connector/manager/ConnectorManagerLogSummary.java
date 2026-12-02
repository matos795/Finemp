package com.finemp.connector.manager;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

record ConnectorManagerLogSummary(
        boolean available,
        State state,
        String observedAt,
        Integer exitCode,
        String logFileName) {

    private static final DateTimeFormatter DISPLAY_TIME =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");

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
        String time = displayTime(observedAt);
        return switch (state) {
            case STARTED -> "Runtime iniciado em " + time;
            case EXITED -> exitCode != null && exitCode == 0
                    ? "Runtime encerrado normalmente em " + time
                    : "Runtime encerrou com código " + exitCode + " em " + time;
            case RUNTIME_FAILED -> "Falha local do runtime em " + time;
        };
    }

    private static String displayTime(String value) {
        try {
            return LocalDateTime.parse(value).format(DISPLAY_TIME);
        } catch (DateTimeParseException invalid) {
            return value;
        }
    }

    @Override
    public String toString() {
        return "ConnectorManagerLogSummary[available=" + available
                + ", state=" + state
                + ", exitCode=" + exitCode
                + "]";
    }
}
