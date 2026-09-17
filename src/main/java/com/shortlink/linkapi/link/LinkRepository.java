package com.shortlink.linkapi.link;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LinkRepository extends JpaRepository<Link, UUID> {

    /**
     * The hot-path lookup. Served by the UNIQUE index on code, so no second index is needed
     * (IRD-001 section 3).
     */
    Optional<Link> findByCode(String code);
}
