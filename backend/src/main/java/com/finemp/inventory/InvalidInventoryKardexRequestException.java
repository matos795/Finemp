package com.finemp.inventory;

/** Parâmetros de leitura do Kardex inválidos (página, tamanho ou período) — 400. */
public class InvalidInventoryKardexRequestException extends RuntimeException {

    public InvalidInventoryKardexRequestException() {
        super("Parâmetros do Kardex inválidos.");
    }
}
