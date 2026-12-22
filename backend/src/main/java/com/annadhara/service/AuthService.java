package com.annadhara.service;

import com.annadhara.model.Donation;
import com.annadhara.model.Organization;
import com.annadhara.model.OrganizationRole;
import com.annadhara.model.UserAccount;
import com.annadhara.model.UserRole;
import com.annadhara.repository.DonationRepository;
import com.annadhara.repository.OrganizationRepository;
import com.annadhara.repository.UserAccountRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    public record SessionInfo(
            String token,
            String username,
            String fullName,
            UserRole role,
            Long organizationId,
            String organizationName,
            boolean organizationVerified,
            String verificationStatus,
            String rejectionReason,
            String contactPhone,
            String address,
            String licenseNumber,
            Double latitude,
            Double longitude) {
    }

    private final UserAccountRepository userAccountRepository;
    private final OrganizationRepository organizationRepository;
    private final DonationRepository donationRepository;
    private final Map<String, Long> activeTokens = new ConcurrentHashMap<>();

    public AuthService(
            UserAccountRepository userAccountRepository,
            OrganizationRepository organizationRepository,
            DonationRepository donationRepository) {
        this.userAccountRepository = userAccountRepository;
        this.organizationRepository = organizationRepository;
        this.donationRepository = donationRepository;
    }

    public SessionInfo login(String username, String password, UserRole expectedRole) {
        UserAccount user = userAccountRepository.findByUsernameIgnoreCase(username.trim())
                .orElseThrow(() -> new InvalidOtpException("Invalid email/username or password."));

        if (!user.getPasswordHash().equals(hashPassword(password))) {
            throw new InvalidOtpException("Invalid email/username or password.");
        }

        if (expectedRole != null && user.getRole() != expectedRole) {
            throw new UnverifiedAccountException(
                    "This account belongs to the " + user.getRole() + " portal. Please switch login tab.");
        }

        String token = UUID.randomUUID().toString();
        activeTokens.put(token, user.getId());
        return toSessionInfo(token, user);
    }

    public Optional<SessionInfo> resolveToken(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        Long userId = activeTokens.get(token.trim());
        if (userId == null) {
            return Optional.empty();
        }
        return userAccountRepository.findById(userId).map(user -> toSessionInfo(token.trim(), user));
    }

    public void logout(String token) {
        if (token != null) {
            activeTokens.remove(token.trim());
        }
    }

    @Transactional
    public SessionInfo registerDonorAccount(
            String username,
            String password,
            String fullName,
            String organizationName,
            String address,
            String licenseNumber,
            String contactPhone,
            Double latitude,
            Double longitude) {

        String cleanUser = username.trim().toLowerCase();
        if (userAccountRepository.findByUsernameIgnoreCase(cleanUser).isPresent()) {
            throw new DonationConflictException("An account with email '" + cleanUser + "' already exists.");
        }

        String cleanOrgName = organizationName.trim();
        if (organizationRepository.findByNameIgnoreCase(cleanOrgName).isPresent()) {
            throw new DonationConflictException(
                    "A kitchen or organization named '" + cleanOrgName + "' is already registered.");
        }

        Organization org = organizationRepository.save(new Organization(
                cleanOrgName,
                OrganizationRole.DONOR,
                address.trim(),
                latitude != null ? latitude : 12.9710,
                longitude != null ? longitude : 77.5110,
                0,
                licenseNumber.trim(),
                false,
                fullName.trim(),
                contactPhone != null ? contactPhone.trim() : "",
                cleanUser));

        UserAccount user = userAccountRepository.save(new UserAccount(
                cleanUser,
                hashPassword(password),
                fullName.trim(),
                UserRole.DONOR,
                org.getId(),
                org.getName()));

        String token = UUID.randomUUID().toString();
        activeTokens.put(token, user.getId());
        return toSessionInfo(token, user);
    }

    @Transactional
    public SessionInfo updateDonorProfile(
            String token,
            String fullName,
            String organizationName,
            String address,
            String licenseNumber,
            String contactPhone,
            Double latitude,
            Double longitude,
            Boolean resubmitForApproval) {
        if (token == null || token.isBlank()) {
            throw new InvalidOtpException("Session expired. Please sign in again.");
        }
        Long userId = activeTokens.get(token.trim());
        if (userId == null) {
            throw new InvalidOtpException("Session expired. Please sign in again.");
        }
        UserAccount user = userAccountRepository.findById(userId)
                .orElseThrow(() -> new InvalidOtpException("Session expired. Please sign in again."));
        if (user.getRole() != UserRole.DONOR || user.getOrganizationId() == null) {
            throw new UnverifiedAccountException("Only donor accounts can update kitchen profile details.");
        }

        Organization org = organizationRepository.findById(user.getOrganizationId())
                .orElseThrow(() -> new DonationNotFoundException(user.getOrganizationId()));

        String previousOrgName = org.getName();
        String newOrgName = organizationName.trim();
        if (!previousOrgName.equalsIgnoreCase(newOrgName)) {
            organizationRepository.findByNameIgnoreCase(newOrgName).ifPresent(existing -> {
                if (!existing.getId().equals(org.getId())) {
                    throw new DonationConflictException(
                            "Another organization named '" + newOrgName + "' already exists.");
                }
            });
        }

        org.setName(newOrgName);
        org.setAddress(address.trim());
        org.setLicenseNumber(licenseNumber.trim());
        org.setContactPerson(fullName.trim());
        org.setContactPhone(contactPhone != null ? contactPhone.trim() : "");
        if (latitude != null) {
            org.setLatitude(latitude);
        }
        if (longitude != null) {
            org.setLongitude(longitude);
        }
        if (Boolean.TRUE.equals(resubmitForApproval) || "REJECTED".equalsIgnoreCase(org.getVerificationStatus())) {
            org.markPending();
        }
        organizationRepository.save(org);

        user.setFullName(fullName.trim());
        user.setOrganizationName(newOrgName);
        userAccountRepository.save(user);

        if (!previousOrgName.equals(newOrgName)) {
            List<Donation> donorDonations = donationRepository
                    .findByDonorOrganizationIdOrDonorNameIgnoreCase(org.getId(), previousOrgName);
            for (Donation d : donorDonations) {
                d.setDonorOrganizationId(org.getId());
                d.setDonorName(newOrgName);
            }
            donationRepository.saveAll(donorDonations);
        }

        return toSessionInfo(token.trim(), user);
    }

    public String hashPassword(String rawPassword) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(("annadhara:" + rawPassword).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private SessionInfo toSessionInfo(String token, UserAccount user) {
        boolean orgVerified = true;
        String orgName = user.getOrganizationName();
        String verificationStatus = "VERIFIED";
        String rejectionReason = "";
        String contactPhone = "";
        String address = "";
        String licenseNumber = "";
        Double latitude = null;
        Double longitude = null;
        if (user.getOrganizationId() != null) {
            Optional<Organization> org = organizationRepository.findById(user.getOrganizationId());
            if (org.isPresent()) {
                Organization o = org.get();
                orgVerified = o.isVerified();
                orgName = o.getName();
                verificationStatus = o.getVerificationStatus() != null
                        ? o.getVerificationStatus()
                        : (orgVerified ? "VERIFIED" : "PENDING");
                rejectionReason = o.getRejectionReason() != null ? o.getRejectionReason() : "";
                contactPhone = o.getContactPhone() != null ? o.getContactPhone() : "";
                address = o.getAddress() != null ? o.getAddress() : "";
                licenseNumber = o.getLicenseNumber() != null ? o.getLicenseNumber() : "";
                latitude = o.getLatitude();
                longitude = o.getLongitude();
            }
        }
        return new SessionInfo(
                token,
                user.getUsername(),
                user.getFullName(),
                user.getRole(),
                user.getOrganizationId(),
                orgName,
                orgVerified,
                verificationStatus,
                rejectionReason,
                contactPhone,
                address,
                licenseNumber,
                latitude,
                longitude);
    }
}
