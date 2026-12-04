package com.finemp.finance.partner;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record BusinessPartnerImportRow(
        @NotNull PartnerPersonType personType,
        @NotBlank @Size(max = 64) String document,
        @NotBlank @Size(min = 2, max = 255) String name,
        @Size(max = 255) String tradeName,
        @NotNull PartnerRole role,
        @Size(max = 80) String phone,
        @Size(max = 255) String email,
        @Size(max = 255) String contactName,
        @Size(max = 150) String city,
        @Size(max = 2) String stateCode,
        @Size(max = 20) String postalCode,
        @Size(max = 255) String street,
        @Size(max = 40) String streetNumber,
        @Size(max = 255) String complement,
        @Size(max = 150) String district,
        @Size(max = 20) String municipalityCode,
        @Size(max = 80) String stateRegistration,
        @Size(max = 80) String municipalRegistration,
        @Size(max = 4000) String notes) {

    BusinessPartnerProfile toProfile() {
        return new BusinessPartnerProfile(
                personType,
                document,
                name,
                tradeName,
                role,
                phone,
                email,
                contactName,
                city,
                stateCode,
                postalCode,
                street,
                streetNumber,
                complement,
                district,
                municipalityCode,
                stateRegistration,
                municipalRegistration,
                notes,
                true);
    }
}
