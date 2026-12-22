package com.annadhara.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.NotBlank;

public class ClaimDonationRequest {

    @NotBlank(message = "ngoName is required")
    @JsonAlias({"claimedByNgo", "ngo"})
    private String ngoName;

    public String getNgoName() {
        return ngoName;
    }

    public void setNgoName(String ngoName) {
        this.ngoName = ngoName;
    }
}
