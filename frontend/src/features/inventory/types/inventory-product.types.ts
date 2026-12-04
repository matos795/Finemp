export interface InventoryProduct {
    id: string
    sku: string | null
    description: string
    unit: string
    salePrice: string
    minimumQuantity: string
    ncm: string | null
    ean: string | null
    active: boolean
    version: number
}

export interface InventoryProductPage {
    items: InventoryProduct[]
    page: number
    size: number
    totalItems: number
    totalPages: number
}

export interface InventoryProductValues {
    sku: string | null
    description: string
    unit: string
    salePrice: string
    minimumQuantity: string
    ncm: string | null
    ean: string | null
}

/** Saldo inicial opcional na criação (#744); vira a primeira entrada de estoque. */
export interface InventoryInitialStock {
    quantity: string
    unitCost: string
    date: string
}
