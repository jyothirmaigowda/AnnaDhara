package com.annadhara.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;

@Entity
@Table(name = "donations")
public class Donation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "donor_organization_id")
    private Long donorOrganizationId;

    @Column(nullable = false, length = 160)
    private String donorName;

    @Column(length = 32)
    private String contactPhone;

    @Column(length = 255)
    private String pickupNotes;

    @Column(nullable = false, length = 255)
    private String foodDescription;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private FoodCategory foodCategory;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private StorageCondition storageCondition;

    @Column(nullable = false)
    private Integer quantityServings;

    @Column(nullable = false)
    private Integer preparedMinutesAgo;

    @Column(nullable = false)
    private Double donorLatitude;

    @Column(nullable = false)
    private Double donorLongitude;

    @Column(length = 255)
    private String donorAddress;

    @Column(nullable = false)
    private Integer urgencyScore;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private UrgencyLevel urgencyLevel;

    @Column(nullable = false)
    private Integer remainingSafeMinutes;

    @Column(nullable = false)
    private Instant expiresAt;

    @Column(nullable = false)
    private Double co2SavedKg;

    @Column(length = 160)
    private String recommendedNgoName;

    private Double recommendedNgoDistanceKm;

    @Column(columnDefinition = "TEXT")
    private String recommendedNgosJson;

    @Column(nullable = false, length = 32)
    private String analysisSource;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private DonationStatus status = DonationStatus.AVAILABLE;

    @Column(length = 160)
    private String claimedByNgo;

    @Column(length = 8)
    private String pickupOtp;

    @Column(nullable = false)
    private Instant createdAt;

    private Instant claimedAt;

    private Instant collectedAt;

    @Version
    private Long version;

    public Donation() {
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getDonorOrganizationId() {
        return donorOrganizationId;
    }

    public void setDonorOrganizationId(Long donorOrganizationId) {
        this.donorOrganizationId = donorOrganizationId;
    }

    public String getContactPhone() {
        return contactPhone;
    }

    public void setContactPhone(String contactPhone) {
        this.contactPhone = contactPhone;
    }

    public String getPickupNotes() {
        return pickupNotes;
    }

    public void setPickupNotes(String pickupNotes) {
        this.pickupNotes = pickupNotes;
    }

    public String getDonorName() {
        return donorName;
    }

    public void setDonorName(String donorName) {
        this.donorName = donorName;
    }

    public String getFoodDescription() {
        return foodDescription;
    }

    public void setFoodDescription(String foodDescription) {
        this.foodDescription = foodDescription;
    }

    public FoodCategory getFoodCategory() {
        return foodCategory;
    }

    public void setFoodCategory(FoodCategory foodCategory) {
        this.foodCategory = foodCategory;
    }

    public StorageCondition getStorageCondition() {
        return storageCondition;
    }

    public void setStorageCondition(StorageCondition storageCondition) {
        this.storageCondition = storageCondition;
    }

    public Integer getQuantityServings() {
        return quantityServings;
    }

    public void setQuantityServings(Integer quantityServings) {
        this.quantityServings = quantityServings;
    }

    public Integer getPreparedMinutesAgo() {
        return preparedMinutesAgo;
    }

    public void setPreparedMinutesAgo(Integer preparedMinutesAgo) {
        this.preparedMinutesAgo = preparedMinutesAgo;
    }

    public Double getDonorLatitude() {
        return donorLatitude;
    }

    public void setDonorLatitude(Double donorLatitude) {
        this.donorLatitude = donorLatitude;
    }

    public Double getDonorLongitude() {
        return donorLongitude;
    }

    public void setDonorLongitude(Double donorLongitude) {
        this.donorLongitude = donorLongitude;
    }

    public String getDonorAddress() {
        return donorAddress;
    }

    public void setDonorAddress(String donorAddress) {
        this.donorAddress = donorAddress;
    }

    public Integer getUrgencyScore() {
        return urgencyScore;
    }

    public void setUrgencyScore(Integer urgencyScore) {
        this.urgencyScore = urgencyScore;
    }

    public UrgencyLevel getUrgencyLevel() {
        return urgencyLevel;
    }

    public void setUrgencyLevel(UrgencyLevel urgencyLevel) {
        this.urgencyLevel = urgencyLevel;
    }

    public Integer getRemainingSafeMinutes() {
        return remainingSafeMinutes;
    }

    public void setRemainingSafeMinutes(Integer remainingSafeMinutes) {
        this.remainingSafeMinutes = remainingSafeMinutes;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(Instant expiresAt) {
        this.expiresAt = expiresAt;
    }

    public Double getCo2SavedKg() {
        return co2SavedKg;
    }

    public void setCo2SavedKg(Double co2SavedKg) {
        this.co2SavedKg = co2SavedKg;
    }

    public String getRecommendedNgoName() {
        return recommendedNgoName;
    }

    public void setRecommendedNgoName(String recommendedNgoName) {
        this.recommendedNgoName = recommendedNgoName;
    }

    public Double getRecommendedNgoDistanceKm() {
        return recommendedNgoDistanceKm;
    }

    public void setRecommendedNgoDistanceKm(Double recommendedNgoDistanceKm) {
        this.recommendedNgoDistanceKm = recommendedNgoDistanceKm;
    }

    public String getRecommendedNgosJson() {
        return recommendedNgosJson;
    }

    public void setRecommendedNgosJson(String recommendedNgosJson) {
        this.recommendedNgosJson = recommendedNgosJson;
    }

    public String getAnalysisSource() {
        return analysisSource;
    }

    public void setAnalysisSource(String analysisSource) {
        this.analysisSource = analysisSource;
    }

    public DonationStatus getStatus() {
        return status;
    }

    public void setStatus(DonationStatus status) {
        this.status = status;
    }

    public String getClaimedByNgo() {
        return claimedByNgo;
    }

    public void setClaimedByNgo(String claimedByNgo) {
        this.claimedByNgo = claimedByNgo;
    }

    public String getPickupOtp() {
        return pickupOtp;
    }

    public void setPickupOtp(String pickupOtp) {
        this.pickupOtp = pickupOtp;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getClaimedAt() {
        return claimedAt;
    }

    public void setClaimedAt(Instant claimedAt) {
        this.claimedAt = claimedAt;
    }

    public Instant getCollectedAt() {
        return collectedAt;
    }

    public void setCollectedAt(Instant collectedAt) {
        this.collectedAt = collectedAt;
    }

    public Long getVersion() {
        return version;
    }

    public void setVersion(Long version) {
        this.version = version;
    }
}
