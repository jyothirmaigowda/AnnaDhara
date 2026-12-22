package com.annadhara.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

public class AiAnalyzeRequest {

    @JsonProperty("food_category")
    private String foodCategory;

    @JsonProperty("storage_condition")
    private String storageCondition;

    @JsonProperty("quantity_servings")
    private Integer quantityServings;

    @JsonProperty("donor_lat")
    private Double donorLat;

    @JsonProperty("donor_lon")
    private Double donorLon;

    @JsonProperty("prepared_minutes_ago")
    private Integer preparedMinutesAgo;

    @JsonProperty("verified_ngos")
    private List<VerifiedNgoItem> verifiedNgos;

    public static class VerifiedNgoItem {
        private Long id;
        private String name;
        private Double latitude;
        private Double longitude;

        @JsonProperty("max_capacity")
        private Integer maxCapacity;

        public VerifiedNgoItem() {
        }

        public VerifiedNgoItem(Long id, String name, Double latitude, Double longitude, Integer maxCapacity) {
            this.id = id;
            this.name = name;
            this.latitude = latitude;
            this.longitude = longitude;
            this.maxCapacity = maxCapacity;
        }

        public Long getId() {
            return id;
        }

        public void setId(Long id) {
            this.id = id;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public Double getLatitude() {
            return latitude;
        }

        public void setLatitude(Double latitude) {
            this.latitude = latitude;
        }

        public Double getLongitude() {
            return longitude;
        }

        public void setLongitude(Double longitude) {
            this.longitude = longitude;
        }

        public Integer getMaxCapacity() {
            return maxCapacity;
        }

        public void setMaxCapacity(Integer maxCapacity) {
            this.maxCapacity = maxCapacity;
        }
    }

    public String getFoodCategory() {
        return foodCategory;
    }

    public void setFoodCategory(String foodCategory) {
        this.foodCategory = foodCategory;
    }

    public String getStorageCondition() {
        return storageCondition;
    }

    public void setStorageCondition(String storageCondition) {
        this.storageCondition = storageCondition;
    }

    public Integer getQuantityServings() {
        return quantityServings;
    }

    public void setQuantityServings(Integer quantityServings) {
        this.quantityServings = quantityServings;
    }

    public Double getDonorLat() {
        return donorLat;
    }

    public void setDonorLat(Double donorLat) {
        this.donorLat = donorLat;
    }

    public Double getDonorLon() {
        return donorLon;
    }

    public void setDonorLon(Double donorLon) {
        this.donorLon = donorLon;
    }

    public Integer getPreparedMinutesAgo() {
        return preparedMinutesAgo;
    }

    public void setPreparedMinutesAgo(Integer preparedMinutesAgo) {
        this.preparedMinutesAgo = preparedMinutesAgo;
    }

    public List<VerifiedNgoItem> getVerifiedNgos() {
        return verifiedNgos;
    }

    public void setVerifiedNgos(List<VerifiedNgoItem> verifiedNgos) {
        this.verifiedNgos = verifiedNgos;
    }
}
