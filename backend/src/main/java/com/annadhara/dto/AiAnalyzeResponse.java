package com.annadhara.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

public class AiAnalyzeResponse {

    @JsonProperty("remaining_safe_minutes")
    private Integer remainingSafeMinutes;

    @JsonProperty("urgency_score")
    private Integer urgencyScore;

    @JsonProperty("urgency_level")
    private String urgencyLevel;

    @JsonProperty("expires_at_iso")
    private String expiresAtIso;

    @JsonProperty("co2_saved_kg")
    private Double co2SavedKg;

    @JsonProperty("recommended_ngos")
    private List<RecommendedNgoDto> recommendedNgos;

    @JsonProperty("triage_summary")
    private String triageSummary;

    private String source = "PYTHON_AI";

    public Integer getRemainingSafeMinutes() {
        return remainingSafeMinutes;
    }

    public void setRemainingSafeMinutes(Integer remainingSafeMinutes) {
        this.remainingSafeMinutes = remainingSafeMinutes;
    }

    public Integer getUrgencyScore() {
        return urgencyScore;
    }

    public void setUrgencyScore(Integer urgencyScore) {
        this.urgencyScore = urgencyScore;
    }

    public String getUrgencyLevel() {
        return urgencyLevel;
    }

    public void setUrgencyLevel(String urgencyLevel) {
        this.urgencyLevel = urgencyLevel;
    }

    public String getExpiresAtIso() {
        return expiresAtIso;
    }

    public void setExpiresAtIso(String expiresAtIso) {
        this.expiresAtIso = expiresAtIso;
    }

    public Double getCo2SavedKg() {
        return co2SavedKg;
    }

    public void setCo2SavedKg(Double co2SavedKg) {
        this.co2SavedKg = co2SavedKg;
    }

    public List<RecommendedNgoDto> getRecommendedNgos() {
        return recommendedNgos;
    }

    public void setRecommendedNgos(List<RecommendedNgoDto> recommendedNgos) {
        this.recommendedNgos = recommendedNgos;
    }

    public String getTriageSummary() {
        return triageSummary;
    }

    public void setTriageSummary(String triageSummary) {
        this.triageSummary = triageSummary;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }
}
