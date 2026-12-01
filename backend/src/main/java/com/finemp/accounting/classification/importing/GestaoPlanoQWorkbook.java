package com.finemp.accounting.classification.importing;

import java.util.List;

public record GestaoPlanoQWorkbook(List<GestaoPlanoQRow> rows) {
    public GestaoPlanoQWorkbook {
        rows = List.copyOf(rows);
    }
}
