package com.annadhara.controller;

import com.annadhara.model.UserRole;
import com.annadhara.service.AuthService;
import com.annadhara.service.InvalidOtpException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@CrossOrigin(origins = "*")
public class AuthController {

    public record LoginRequest(
            @NotBlank(message = "Username or email is required") String username,
            @NotBlank(message = "Password is required") String password,
            UserRole expectedRole) {
    }

    public record RegisterDonorRequest(
            @NotBlank(message = "Email is required") String username,
            @NotBlank(message = "Password is required") String password,
            @NotBlank(message = "Contact person name is required") String fullName,
            @NotBlank(message = "Kitchen or donor name is required") String organizationName,
            @NotBlank(message = "Address is required") String address,
            @NotBlank(message = "FSSAI or registration ID is required") String licenseNumber,
            String contactPhone,
            Double latitude,
            Double longitude) {
    }

    public record UpdateDonorProfileRequest(
            @NotBlank(message = "Contact person name is required") String fullName,
            @NotBlank(message = "Kitchen or donor name is required") String organizationName,
            @NotBlank(message = "Address is required") String address,
            @NotBlank(message = "FSSAI or registration ID is required") String licenseNumber,
            String contactPhone,
            Double latitude,
            Double longitude,
            Boolean resubmitForApproval) {
    }

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/login")
    public AuthService.SessionInfo login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request.username(), request.password(), request.expectedRole());
    }

    @PostMapping("/register-donor")
    public ResponseEntity<AuthService.SessionInfo> registerDonor(
            @Valid @RequestBody RegisterDonorRequest request) {
        AuthService.SessionInfo session = authService.registerDonorAccount(
                request.username(),
                request.password(),
                request.fullName(),
                request.organizationName(),
                request.address(),
                request.licenseNumber(),
                request.contactPhone(),
                request.latitude(),
                request.longitude());
        return ResponseEntity.status(HttpStatus.CREATED).body(session);
    }

    @GetMapping("/me")
    public AuthService.SessionInfo me(
            @RequestHeader(name = "X-Auth-Token", required = false) String token) {
        return authService.resolveToken(token)
                .orElseThrow(() -> new InvalidOtpException("Session expired. Please sign in again."));
    }

    @PutMapping("/donor-profile")
    public AuthService.SessionInfo updateDonorProfile(
            @RequestHeader(name = "X-Auth-Token", required = false) String token,
            @Valid @RequestBody UpdateDonorProfileRequest request) {
        return authService.updateDonorProfile(
                token,
                request.fullName(),
                request.organizationName(),
                request.address(),
                request.licenseNumber(),
                request.contactPhone(),
                request.latitude(),
                request.longitude(),
                request.resubmitForApproval());
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @RequestHeader(name = "X-Auth-Token", required = false) String token) {
        authService.logout(token);
        return ResponseEntity.noContent().build();
    }
}
