package com.yahyaelomari.healthpack.identity.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.yahyaelomari.healthpack.identity.domain.LinkType;
import com.yahyaelomari.healthpack.identity.domain.UserLink;
import com.yahyaelomari.healthpack.identity.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.test.context.jdbc.Sql;

/** The demo data still fits the tables and the entities. scripts/demo-data.sh loads the same file. */
@DataJpaTest
@Sql("file:../../infra/demo/identity.sql")
class DemoDataTest extends AbstractIntegrationTest {

    @Autowired
    private UserLinkRepository links;

    @Test
    void theTwoDemoLoginsAreLinked() {
        assertThat(links.findAll()).extracting(UserLink::getType).contains(LinkType.PATIENT, LinkType.PRACTITIONER);
    }
}
