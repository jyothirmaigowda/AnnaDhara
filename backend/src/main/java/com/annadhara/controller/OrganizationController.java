package com.annadhara.controller;

import com.annadhara.dto.CreateOrganizationRequest;
import com.annadhara.model.Donation;
import com.annadhara.model.Organization;
import com.annadhara.model.OrganizationRole;
import com.annadhara.model.UserAccount;
import com.annadhara.model.UserRole;
import com.annadhara.repository.DonationRepository;
import com.annadhara.repository.OrganizationRepository;
import com.annadhara.repository.UserAccountRepository;
import com.annadhara.service.AuthService;
import com.annadhara.service.DonationConflictException;
import com.annadhara.service.DonationNotFoundException;
import com.annadhara.service.InvalidOtpException;
import com.annadhara.service.UnverifiedAccountException;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/organizations")
@CrossOrigin(origins = "*")
public class OrganizationController {

    private final OrganizationRepository organizationRepository;
    private final UserAccountRepository userAccountRepository;
    private final DonationRepository donationRepository;
    private final AuthService authService;

    public OrganizationController(
            OrganizationRepository organizationRepository,
            UserAccountRepository userAccountRepository,
            DonationRepository donationRepository,
            AuthService authService) {
        this.organizationRepository = organizationRepository;
        this.userAccountRepository = userAccountRepository;
        this.donationRepository = donationRepository;
        this.authService = authService;
    }

    @GetMapping
    public List<Organization> listOrganizations(
            @RequestParam(name = "role", required = false) OrganizationRole role,
            @RequestParam(name = "verifiedOnly", defaultValue = "false") boolean verifiedOnly) {
        if (role != null) {
            return verifiedOnly
                    ? organizationRepository.findByRoleAndVerifiedTrueOrderByNameAsc(role)
                    : organizationRepository.findByRoleOrderByNameAsc(role);
        }
        List<Organization> all = organizationRepository.findAll();
        return verifiedOnly ? all.stream().filter(Organization::isVerified).toList() : all;
    }

    @PostMapping
    public ResponseEntity<Organization> registerOrganization(
            @Valid @RequestBody CreateOrganizationRequest request,
            @RequestHeader(name = "X-Auth-Token", required = false) String token) {
        requireDispatchIfTokenPresent(token);
        String cleanName = request.getName().trim();
        if (organizationRepository.findByNameIgnoreCase(cleanName).isPresent()) {
            throw new DonationConflictException("An organization named '" + cleanName + "' already exists.");
        }

        boolean verified = Boolean.TRUE.equals(request.getVerified());
        Organization org = new Organization(
                cleanName,
                request.getRole(),
                request.getAddress().trim(),
                request.getLatitude(),
                request.getLongitude(),
                request.getMaxCapacity() != null ? request.getMaxCapacity() : 0,
                request.getLicenseNumber().trim(),
                verified,
                safeTrim(request.getContactPerson()),
                safeTrim(request.getContactPhone()),
                safeTrim(request.getEmail()));
        return ResponseEntity.status(HttpStatus.CREATED).body(organizationRepository.save(org));
    }

    @PutMapping("/{id}")
    @Transactional
    public Organization updateOrganization(
            @PathVariable("id") Long id,
            @Valid @RequestBody CreateOrganizationRequest request,
            @RequestHeader(name = "X-Auth-Token", required = false) String token) {
        requireDispatchIfTokenPresent(token);
        Organization org = organizationRepository.findById(id)
                .orElseThrow(() -> new DonationNotFoundException(id));

        String previousName = org.getName();
        String newName = request.getName().trim();
        if (!previousName.equalsIgnoreCase(newName)) {
            organizationRepository.findByNameIgnoreCase(newName).ifPresent(existing -> {
                if (!existing.getId().equals(org.getId())) {
                    throw new DonationConflictException("An organization named '" + newName + "' already exists.");
                }
            });
        }

        org.setName(newName);
        org.setRole(request.getRole());
        org.setAddress(request.getAddress().trim());
        org.setLatitude(request.getLatitude());
        org.setLongitude(request.getLongitude());
        org.setMaxCapacity(request.getMaxCapacity() != null ? request.getMaxCapacity() : 0);
        org.setLicenseNumber(request.getLicenseNumber().trim());
        org.setContactPerson(safeTrim(request.getContactPerson()));
        org.setContactPhone(safeTrim(request.getContactPhone()));
        org.setEmail(safeTrim(request.getEmail()));
        if (request.getVerified() != null) {
            if (Boolean.TRUE.equals(request.getVerified())) {
                org.setVerified(true);
            } else {
                org.markPending();
            }
        }
        Organization saved = organizationRepository.save(org);

        if (!previousName.equals(newName)) {
            List<UserAccount> users = userAccountRepository.findByOrganizationId(org.getId());
            for (UserAccount user : users) {
                user.setOrganizationName(newName);
            }
            userAccountRepository.saveAll(users);

            List<Donation> donations = donationRepository
                    .findByDonorOrganizationIdOrDonorNameIgnoreCase(org.getId(), previousName);
            for (Donation d : donations) {
                d.setDonorOrganizationId(org.getId());
                d.setDonorName(newName);
            }
            donationRepository.saveAll(donations);
        }

        return saved;
    }

    @PostMapping("/{id}/verify")
    public Organization verifyOrganization(
            @PathVariable("id") Long id,
            @RequestHeader(name = "X-Auth-Token", required = false) String token) {
        requireDispatchIfTokenPresent(token);
        Organization org = organizationRepository.findById(id)
                .orElseThrow(() -> new DonationNotFoundException(id));
        org.setVerified(true);
        return organizationRepository.save(org);
    }

    @PostMapping("/{id}/revoke")
    public Organization revokeOrganization(
            @PathVariable("id") Long id,
            @RequestHeader(name = "X-Auth-Token", required = false) String token) {
        requireDispatchIfTokenPresent(token);
        Organization org = organizationRepository.findById(id)
                .orElseThrow(() -> new DonationNotFoundException(id));
        org.markPending();
        return organizationRepository.save(org);
    }

    @PostMapping("/{id}/reject")
    public Organization rejectOrganization(
            @PathVariable("id") Long id,
            @RequestBody(required = false) Map<String, String> body,
            @RequestHeader(name = "X-Auth-Token", required = false) String token) {
        requireDispatchIfTokenPresent(token);
        Organization org = organizationRepository.findById(id)
                .orElseThrow(() -> new DonationNotFoundException(id));
        String reason = body != null ? body.get("reason") : "";
        org.markRejected(reason);
        return organizationRepository.save(org);
    }

    private void requireDispatchIfTokenPresent(String token) {
        if (token == null || token.isBlank()) {
            return;
        }
        AuthService.SessionInfo session = authService.resolveToken(token)
                .orElseThrow(() -> new InvalidOtpException("Session expired. Please sign in again."));
        if (session.role() != UserRole.DISPATCH_MANAGER) {
            throw new UnverifiedAccountException(
                    "Only the Dispatch Manager can add, edit, or verify Ashramas and contacts.");
        }
    }

    private String safeTrim(String value) {
        return value == null ? "" : value.trim();
    }
}
