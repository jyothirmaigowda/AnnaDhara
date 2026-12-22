package com.annadhara.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public class CollectDonationRequest {

    @NotBlank(message = "4-digit otp is required")
    @Pattern(regexp = "\\d{4}", message = "OTP must be a 4-digit numeric PIN")
    @JsonAlias({"pickupOtp", "pin"})
    private String otp;

    public String getOtp() {
        return otp;
    }

    public void setOtp(String otp) {
        this.otp = otp;
    }
}
