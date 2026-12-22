package com.annadhara.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "organizations")
public class Organization {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 160)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private OrganizationRole role;

    @Column(nullable = false, length = 255)
    private String address;

    @Column(nullable = false)
    private Double latitude;

    @Column(nullable = false)
    private Double longitude;

    @Column(nullable = false)
    private Integer maxCapacity;

    @Column(nullable = false, length = 80)
    private String licenseNumber;

    @Column(length = 120)
    private String contactPerson;

    @Column(length = 32)
    private String contactPhone;

    @Column(length = 160)
    private String email;

    @Column(nullable = false)
    private boolean verified = true;

    @Column(nullable = false, length = 24)
    private String verificationStatus = "VERIFIED";

    @Column(length = 255)
    private String rejectionReason = "";

    public Organization() {
    }

    public Organization(
            String name,
            OrganizationRole role,
            String address,
            Double latitude,
            Double longitude,
            Integer maxCapacity,
            String licenseNumber) {
        this(name, role, address, latitude, longitude, maxCapacity, licenseNumber, true, "", "", "");
    }

    public Organization(
            String name,
            OrganizationRole role,
            String address,
            Double latitude,
            Double longitude,
            Integer maxCapacity,
            String licenseNumber,
            boolean verified,
            String contactPerson,
            String contactPhone,
            String email) {
        this.name = name;
        this.role = role;
        this.address = address;
        this.latitude = latitude;
        this.longitude = longitude;
        this.maxCapacity = maxCapacity;
        this.licenseNumber = licenseNumber;
        this.verified = verified;
        this.verificationStatus = verified ? "VERIFIED" : "PENDING";
        this.contactPerson = contactPerson;
        this.contactPhone = contactPhone;
        this.email = email;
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

    public OrganizationRole getRole() {
        return role;
    }

    public void setRole(OrganizationRole role) {
        this.role = role;
    }

    public String getAddress() {
        return address;
    }

    public void setAddress(String address) {
        this.address = address;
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

    public String getLicenseNumber() {
        return licenseNumber;
    }

    public void setLicenseNumber(String licenseNumber) {
        this.licenseNumber = licenseNumber;
    }

    public String getContactPerson() {
        return contactPerson;
    }

    public void setContactPerson(String contactPerson) {
        this.contactPerson = contactPerson;
    }

    public String getContactPhone() {
        return contactPhone;
    }

    public void setContactPhone(String contactPhone) {
        this.contactPhone = contactPhone;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public boolean isVerified() {
        return verified;
    }

    public void setVerified(boolean verified) {
        this.verified = verified;
        if (verified) {
            this.verificationStatus = "VERIFIED";
            this.rejectionReason = "";
        } else if (!"REJECTED".equalsIgnoreCase(this.verificationStatus)) {
            this.verificationStatus = "PENDING";
        }
    }

    public void markPending() {
        this.verified = false;
        this.verificationStatus = "PENDING";
        this.rejectionReason = "";
    }

    public void markRejected(String reason) {
        this.verified = false;
        this.verificationStatus = "REJECTED";
        this.rejectionReason = reason == null ? "" : reason.trim();
    }

    public String getRejectionReason() {
        return rejectionReason;
    }

    public void setRejectionReason(String rejectionReason) {
        this.rejectionReason = rejectionReason;
    }

    public String getVerificationStatus() {
        return verificationStatus;
    }

    public void setVerificationStatus(String verificationStatus) {
        this.verificationStatus = verificationStatus;
    }
}
