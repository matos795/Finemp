package com.finemp.implementation;

public record CompanyImplementationSignalsResponse(
        ImplementationSignalState bankAccounts,
        ImplementationSignalState financialCategories,
        ImplementationSignalState resultCenters,
        ImplementationSignalState inventoryProducts,
        ImplementationSignalState assets) {
}
