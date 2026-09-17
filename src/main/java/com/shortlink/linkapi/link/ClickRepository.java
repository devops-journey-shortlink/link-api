package com.shortlink.linkapi.link;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClickRepository extends JpaRepository<Click, Long> {

    long countByLinkId(UUID linkId);
}
