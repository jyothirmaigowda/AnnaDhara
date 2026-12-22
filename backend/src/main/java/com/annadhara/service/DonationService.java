package com.annadhara.service;

import com.annadhara.dto.AiAnalyzeResponse;
import com.annadhara.dto.CreateDonationRequest;
import com.annadhara.dto.DashboardStatsDto;
import com.annadhara.dto.RecommendedNgoDto;
import com.annadhara.model.Donation;
import com.annadhara.model.DonationStatus;
import com.annadhara.model.Organization;
import com.annadhara.model.OrganizationRole;
import com.annadhara.model.UrgencyLevel;
import com.annadhara.repository.DonationRepository;
import com.annadhara.repository.OrganizationRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DonationService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final DonationRepository donationRepository;
    private final OrganizationRepository organizationRepository;
    private final TriageClientService triageClientService;
    private final ObjectMapper objectMapper;

    public DonationService(
            DonationRepository donationRepository,
            OrganizationRepository organizationRepository,
            TriageClientService triageClientService,
            ObjectMapper objectMapper) {
        this.donationRepository = donationRepository;
        this.organizationRepository = organizationRepository;
        this.triageClientService = triageClientService;
        this.objectMapper = objectMapper;
    }

    public List<Donation> listDonations() {
        return donationRepository.findAllOrderedByFcfs();
    }

    @Transactional
    public Donation createDonation(CreateDonationRequest request) {
        String donorName = request.getDonorName().trim();
        Organization donorOrg = organizationRepository
                .findByNameIgnoreCaseAndRole(donorName, OrganizationRole.DONOR)
                .orElseThrow(() -> new UnverifiedAccountException(
                        "Donor '" + donorName + "' is not registered. Register and verify the donor account first."));

        if (!donorOrg.isVerified()) {
            if ("REJECTED".equalsIgnoreCase(donorOrg.getVerificationStatus())) {
                throw new UnverifiedAccountException(
                        "Donor account '" + donorName + "' was declined by Dispatch Manager. Please update your profile and resubmit for approval.");
            }
            throw new UnverifiedAccountException(
                    "Donor account '" + donorName + "' is pending verification and cannot post surplus food yet.");
        }

        List<Organization> verifiedNgos = organizationRepository
                .findByRoleAndVerifiedTrueOrderByNameAsc(OrganizationRole.NGO);

        double lat = request.getDonorLatitude() != null ? request.getDonorLatitude() : donorOrg.getLatitude();
        double lon = request.getDonorLongitude() != null ? request.getDonorLongitude() : donorOrg.getLongitude();

        AiAnalyzeResponse analysis = triageClientService.analyzeDonation(
                request.getFoodCategory(),
                request.getStorageCondition(),
                request.getQuantityServings(),
                lat,
                lon,
                request.getPreparedMinutesAgo(),
                verifiedNgos);

        Donation donation = new Donation();
        donation.setDonorOrganizationId(donorOrg.getId());
        donation.setDonorName(donorOrg.getName());
        donation.setContactPhone(resolveContactPhone(request, donorOrg));
        donation.setPickupNotes(request.getPickupNotes() != null ? request.getPickupNotes().trim() : "");
        String desc = request.getFoodDescription();
        donation.setFoodDescription((desc == null || desc.isBlank())
                ? formatDefaultDescription(request)
                : desc.trim());
        donation.setFoodCategory(request.getFoodCategory());
        donation.setStorageCondition(request.getStorageCondition());
        donation.setQuantityServings(request.getQuantityServings());
        donation.setPreparedMinutesAgo(request.getPreparedMinutesAgo());
        donation.setDonorLatitude(lat);
        donation.setDonorLongitude(lon);
        donation.setDonorAddress(resolveAddress(request, donorOrg));

        donation.setUrgencyScore(analysis.getUrgencyScore());
        donation.setUrgencyLevel(UrgencyLevel.valueOf(analysis.getUrgencyLevel()));
        donation.setRemainingSafeMinutes(analysis.getRemainingSafeMinutes());
        donation.setExpiresAt(OffsetDateTime.parse(analysis.getExpiresAtIso()).toInstant());
        donation.setCo2SavedKg(analysis.getCo2SavedKg());
        donation.setAnalysisSource(analysis.getSource());
        donation.setStatus(DonationStatus.AVAILABLE);
        donation.setCreatedAt(Instant.now());

        List<RecommendedNgoDto> recs = analysis.getRecommendedNgos();
        if (recs != null && !recs.isEmpty()) {
            RecommendedNgoDto top = recs.get(0);
            donation.setRecommendedNgoName(top.getName());
            donation.setRecommendedNgoDistanceKm(top.getDistanceKm());
            donation.setRecommendedNgosJson(serializeRecommendations(recs));
        } else {
            donation.setRecommendedNgosJson("[]");
        }

        return donationRepository.save(donation);
    }

    @Transactional
    public Donation claimDonation(Long id, String ngoName) {
        String cleanNgoName = ngoName.trim();
        Organization ngoOrg = organizationRepository
                .findByNameIgnoreCaseAndRole(cleanNgoName, OrganizationRole.NGO)
                .orElseThrow(() -> new UnverifiedAccountException(
                        "NGO '" + cleanNgoName + "' is not registered. Only verified NGOs can claim surplus food."));

        if (!ngoOrg.isVerified()) {
            throw new UnverifiedAccountException(
                    "NGO account '" + cleanNgoName + "' is pending verification and cannot claim donations yet.");
        }

        Donation donation = donationRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new DonationNotFoundException(id));

        if (donation.getStatus() != DonationStatus.AVAILABLE) {
            throw new DonationConflictException(
                    "Donation #" + id + " is already " + donation.getStatus()
                            + (donation.getClaimedByNgo() != null ? " by " + donation.getClaimedByNgo() : ""));
        }

        String pin = String.format("%04d", 1000 + RANDOM.nextInt(9000));
        donation.setStatus(DonationStatus.CLAIMED);
        donation.setClaimedByNgo(ngoOrg.getName());
        donation.setPickupOtp(pin);
        donation.setClaimedAt(Instant.now());

        return donationRepository.save(donation);
    }

    @Transactional
    public Donation collectDonation(Long id, String otp) {
        Donation donation = donationRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new DonationNotFoundException(id));

        if (donation.getStatus() != DonationStatus.CLAIMED) {
            throw new DonationConflictException(
                    "Donation #" + id + " must be in CLAIMED state before collection (current: "
                            + donation.getStatus() + ")");
        }

        if (donation.getPickupOtp() == null || !donation.getPickupOtp().equals(otp.trim())) {
            throw new InvalidOtpException("Invalid 4-digit pickup PIN for donation #" + id);
        }

        donation.setStatus(DonationStatus.COLLECTED);
        donation.setCollectedAt(Instant.now());
        return donationRepository.save(donation);
    }

    public DashboardStatsDto getStats() {
        List<Donation> all = donationRepository.findAll();
        long mealsRescued = all.stream()
                .filter(d -> d.getStatus() == DonationStatus.COLLECTED)
                .mapToLong(Donation::getQuantityServings)
                .sum();
        double co2Prevented = all.stream()
                .filter(d -> d.getStatus() == DonationStatus.COLLECTED)
                .mapToDouble(Donation::getCo2SavedKg)
                .sum();
        long available = all.stream().filter(d -> d.getStatus() == DonationStatus.AVAILABLE).count();
        long claimed = all.stream().filter(d -> d.getStatus() == DonationStatus.CLAIMED).count();
        long collected = all.stream().filter(d -> d.getStatus() == DonationStatus.COLLECTED).count();

        return new DashboardStatsDto(
                mealsRescued,
                Math.round(co2Prevented * 100.0) / 100.0,
                available,
                claimed,
                collected,
                triageClientService.isAiServiceOnline());
    }

    private String formatDefaultDescription(CreateDonationRequest request) {
        return switch (request.getFoodCategory()) {
            case COOKED_MEAL -> "Freshly Prepared Cooked Meal Batch (" + request.getQuantityServings() + " servings)";
            case BAKERY -> "Surplus Bakery & Bread Assortment (" + request.getQuantityServings() + " servings)";
            case PRODUCE -> "Fresh Produce & Cut Fruit Batch (" + request.getQuantityServings() + " servings)";
            case PACKAGED -> "Sealed Packaged Food Lot (" + request.getQuantityServings() + " servings)";
        };
    }

    private String resolveAddress(CreateDonationRequest request, Organization donorOrg) {
        if (request.getDonorAddress() != null && !request.getDonorAddress().isBlank()) {
            return request.getDonorAddress().trim();
        }
        return donorOrg.getAddress() != null ? donorOrg.getAddress() : "Bengaluru";
    }

    private String resolveContactPhone(CreateDonationRequest request, Organization donorOrg) {
        if (request.getContactPhone() != null && !request.getContactPhone().isBlank()) {
            return request.getContactPhone().trim();
        }
        return donorOrg.getContactPhone() != null ? donorOrg.getContactPhone() : "";
    }

    private String serializeRecommendations(List<RecommendedNgoDto> recs) {
        try {
            return objectMapper.writeValueAsString(recs);
        } catch (JsonProcessingException ex) {
            return "[]";
        }
    }
}
