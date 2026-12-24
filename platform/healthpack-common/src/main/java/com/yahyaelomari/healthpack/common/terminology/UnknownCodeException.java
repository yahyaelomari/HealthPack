package com.yahyaelomari.healthpack.common.terminology;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import com.yahyaelomari.healthpack.proto.terminology.ConceptCategory;
import java.util.Locale;
import org.springframework.http.HttpStatus;

/** A new record can't use this code. */
public class UnknownCodeException extends ProblemException {

    public UnknownCodeException(ConceptCategory category, String code) {
        super(
                HttpStatus.BAD_REQUEST,
                "No %s has the code %s".formatted(category.name().toLowerCase(Locale.ROOT), code));
    }
}
