package com.annadhara.repository;

import com.annadhara.model.Donation;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DonationRepository extends JpaRepository<Donation, Long> {

    @Query("""
            SELECT d FROM Donation d
            ORDER BY CASE d.status
                WHEN com.annadhara.model.DonationStatus.AVAILABLE THEN 0
                WHEN com.annadhara.model.DonationStatus.CLAIMED THEN 1
                ELSE 2
            END ASC, d.id ASC
            """)
    List<Donation> findAllOrderedByFcfs();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT d FROM Donation d WHERE d.id = :id")
    Optional<Donation> findByIdForUpdate(@Param("id") Long id);

    List<Donation> findByDonorOrganizationIdOrDonorNameIgnoreCase(Long donorOrganizationId, String donorName);
}
