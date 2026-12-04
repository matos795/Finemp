import type {
    BusinessPartnerRole,
    PartnerPersonType,
} from "./business-partner.types.ts"

export interface BusinessPartnerImportRow {
    personType: PartnerPersonType
    document: string
    name: string
    tradeName?: string
    role: BusinessPartnerRole
    phone?: string
    email?: string
    contactName?: string
    city?: string
    stateCode?: string
    postalCode?: string
    street?: string
    streetNumber?: string
    complement?: string
    district?: string
    municipalityCode?: string
    stateRegistration?: string
    municipalRegistration?: string
    notes?: string
}

export type BusinessPartnerImportStatus =
    | "READY"
    | "ALREADY_EXISTS"
    | "INVALID_DOCUMENT"
    | "INVALID_ROW"
    | "CONFLICTING_DUPLICATE"

export interface BusinessPartnerImportPreviewRow {
    rowNumber: number
    name: string
    status: BusinessPartnerImportStatus
}

export interface BusinessPartnerImportPreview {
    ready: number
    alreadyExists: number
    invalid: number
    rows: BusinessPartnerImportPreviewRow[]
}

export interface BusinessPartnerImportApplyResult {
    created: number
    alreadyExists: number
}
