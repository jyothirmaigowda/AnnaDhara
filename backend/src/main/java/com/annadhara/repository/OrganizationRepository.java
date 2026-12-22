package com.annadhara.repository;

import com.annadhara.model.Organization;
import com.annadhara.model.OrganizationRole;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrganizationRepository extends JpaRepository<Organization, Long> {

    List<Organization> findByRoleOrderByNameAsc(OrganizationRole role);

    List<Organization> findByRoleAndVerifiedTrueOrderByNameAsc(OrganizationRole role);

    Optional<Organization> findByNameIgnoreCase(String name);

    Optional<Organization> findByNameIgnoreCaseAndRole(String name, OrganizationRole role);
}
