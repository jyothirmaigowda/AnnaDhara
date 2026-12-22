package com.annadhara.service;

public class DonationNotFoundException extends RuntimeException {
    public DonationNotFoundException(Long id) {
        super("Donation batch not found with id: " + id);
    }
}
