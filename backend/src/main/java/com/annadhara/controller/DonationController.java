package com.annadhara.controller;

import com.annadhara.dto.ClaimDonationRequest;
import com.annadhara.dto.CollectDonationRequest;
import com.annadhara.dto.CreateDonationRequest;
import com.annadhara.dto.DashboardStatsDto;
import com.annadhara.model.Donation;
import com.annadhara.model.UserRole;
import com.annadhara.service.AuthService;
import com.annadhara.service.DonationService;
import com.annadhara.service.InvalidOtpException;
import com.annadhara.service.TriageClientService;
import com.annadhara.service.UnverifiedAccountException;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@CrossOrigin(origins = "*")
public class DonationController {

    private final DonationService donationService;
    private final TriageClientService triageClientService;
    private final AuthService authService;

    public DonationController(
            DonationService donationService,
            TriageClientService triageClientService,
            AuthService authService) {
        this.donationService = donationService;
        this.triageClientService = triageClientService;
        this.authService = authService;
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of(
                "status", "UP",
                "service", "annadhara-spring-core",
                "aiServiceOnline", triageClientService.isAiServiceOnline());
    }

    @GetMapping("/stats")
    public DashboardStatsDto getStats() {
        return donationService.getStats();
    }

    @GetMapping("/donations")
    public List<Donation> listDonations() {
        return donationService.listDonations();
    }

    @PostMapping("/donations")
    public ResponseEntity<Donation> createDonation(
            @Valid @RequestBody CreateDonationRequest request,
            @RequestHeader(name = "X-Auth-Token", required = false) String token) {
        if (token != null && !token.isBlank()) {
            AuthService.SessionInfo session = authService.resolveToken(token)
                    .orElseThrow(() -> new InvalidOtpException("Session expired. Please sign in again."));
            if (session.role() == UserRole.DONOR && session.organizationName() != null) {
                request.setDonorName(session.organizationName());
            }
        }
        Donation created = donationService.createDonation(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PostMapping("/donations/{id}/claim")
    public Donation claimDonation(
            @PathVariable("id") Long id,
            @Valid @RequestBody ClaimDonationRequest request,
            @RequestHeader(name = "X-Auth-Token", required = false) String token) {
        requireDispatchIfTokenPresent(token);
        return donationService.claimDonation(id, request.getNgoName());
    }

    @PostMapping("/donations/{id}/collect")
    public Donation collectDonation(
            @PathVariable("id") Long id,
            @Valid @RequestBody CollectDonationRequest request,
            @RequestHeader(name = "X-Auth-Token", required = false) String token) {
        requireDispatchIfTokenPresent(token);
        return donationService.collectDonation(id, request.getOtp());
    }

    private void requireDispatchIfTokenPresent(String token) {
        if (token == null || token.isBlank()) {
            return;
        }
        AuthService.SessionInfo session = authService.resolveToken(token)
                .orElseThrow(() -> new InvalidOtpException("Session expired. Please sign in again."));
        if (session.role() != UserRole.DISPATCH_MANAGER) {
            throw new UnverifiedAccountException(
                    "Only the Dispatch Manager can assign Ashramas or verify pickup handovers.");
        }
    }
}
