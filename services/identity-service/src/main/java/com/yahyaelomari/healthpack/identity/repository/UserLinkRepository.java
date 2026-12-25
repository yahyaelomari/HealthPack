package com.yahyaelomari.healthpack.identity.repository;

import com.yahyaelomari.healthpack.identity.domain.LinkType;
import com.yahyaelomari.healthpack.identity.domain.UserLink;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserLinkRepository extends JpaRepository<UserLink, UUID> {

    /** At most one link per type, so two rows. */
    List<UserLink> findBySubject(String subject);

    /** At most one: nobody shares a record. */
    Optional<UserLink> findByTypeAndTargetId(LinkType type, UUID targetId);
}
