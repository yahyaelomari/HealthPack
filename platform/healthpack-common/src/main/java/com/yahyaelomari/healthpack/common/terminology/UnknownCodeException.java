package com.yahyaelomari.healthpack.common.terminology;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import com.yahyaelomari.healthpack.proto.terminology.ConceptCategory;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;

/** A new record can't use this code. */
public class UnknownCodeException extends ProblemException {

    public UnknownCodeException(Set<ConceptCategory> categories, String code) {
        super(
                HttpStatus.BAD_REQUEST,
                "No %s has the code %s"
                        .formatted(
                                categories.stream()
                                        .map(category -> category.name().toLowerCase(Locale.ROOT))
                                        .collect(Collectors.joining(" or ")),
                                code));
    }
}
