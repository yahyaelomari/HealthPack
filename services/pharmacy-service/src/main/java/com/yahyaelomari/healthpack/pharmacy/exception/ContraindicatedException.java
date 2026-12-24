package com.yahyaelomari.healthpack.pharmacy.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import com.yahyaelomari.healthpack.pharmacy.api.dto.InteractionResponse;
import java.util.List;
import org.springframework.http.HttpStatus;

/**
 * The drug must never be taken together with another one of the patient, and nobody wrote down why it has to be, or
 * only about other drugs than this one.
 *
 * <p>The drugs are in {@code interactions} of the answer, and not in the message: that one can end up in a trace.
 */
public class ContraindicatedException extends ProblemException {

    /** @param interactions everything that was found, the worst first */
    public ContraindicatedException(List<InteractionResponse> interactions) {
        super(
                HttpStatus.UNPROCESSABLE_CONTENT,
                "This drug must not be taken together with another one that the patient takes. "
                        + "To prescribe it anyway, send the reason as overrideReason, "
                        + "and the codes of the drugs that it is about as overrideDrugs");
        getBody().setProperty("interactions", interactions);
    }
}
