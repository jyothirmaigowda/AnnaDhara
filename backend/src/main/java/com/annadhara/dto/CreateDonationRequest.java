package com.annadhara.dto;

import com.annadhara.model.FoodCategory;
import com.annadhara.model.StorageCondition;
import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public class CreateDonationRequest {

    @NotBlank(message = "donorName is required")
    private String donorName;

    private String foodDescription;

    @NotNull(message = "foodCategory is required")
    private FoodCategory foodCategory;

    @NotNull(message = "storageCondition is required")
    private StorageCondition storageCondition;

    @NotNull(message = "quantityServings is required")
    @Min(value = 1, message = "quantityServings must be at least 1")
    @Max(value = 50000, message = "quantityServings must be <= 50000")
    private Integer quantityServings;

    @NotNull(message = "preparedMinutesAgo is required")
    @Min(value = 0, message = "preparedMinutesAgo cannot be negative")
    @Max(value = 10080, message = "preparedMinutesAgo must be <= 10080")
    private Integer preparedMinutesAgo;

    @NotNull(message = "donorLatitude is required")
    @JsonAlias({"donorLat", "latitude"})
    private Double donorLatitude;

    @NotNull(message = "donorLongitude is required")
    @JsonAlias({"donorLon", "longitude"})
    private Double donorLongitude;

    @JsonAlias({"address"})
    private String donorAddress;

    private String contactPhone;

    private String pickupNotes;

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
}
