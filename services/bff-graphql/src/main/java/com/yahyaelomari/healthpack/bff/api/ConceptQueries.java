package com.yahyaelomari.healthpack.bff.api;

import com.yahyaelomari.healthpack.bff.access.Login;
import com.yahyaelomari.healthpack.bff.api.dto.Concept;
import com.yahyaelomari.healthpack.bff.api.dto.ConceptCategory;
import com.yahyaelomari.healthpack.bff.exception.BadRequestException;
import com.yahyaelomari.healthpack.bff.exception.NotForYouException;
import com.yahyaelomari.healthpack.bff.grpc.ConceptClient;
import com.yahyaelomari.healthpack.common.security.Roles;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.QueryMapping;
import org.springframework.stereotype.Controller;

/** Finds the official code for what a practitioner types. */
@Controller
@RequiredArgsConstructor
public class ConceptQueries {

    private static final int SHORTEST = 2;
    private static final int LONGEST = 100;

    private final ConceptClient concepts;

    @QueryMapping
    public List<Concept> concepts(@Argument ConceptCategory category, @Argument String text) {
        if (!Login.current().has(Roles.PRACTITIONER)) {
            throw new NotForYouException("the search for codes");
        }
        String wanted = text.strip();
        if (wanted.length() < SHORTEST
                || wanted.length() > LONGEST
                || wanted.chars().anyMatch(Character::isISOControl)) {
            throw new BadRequestException("Search with %d to %d characters".formatted(SHORTEST, LONGEST));
        }
        return concepts.search(category, wanted);
    }
}
