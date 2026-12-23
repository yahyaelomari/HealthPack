package com.yahyaelomari.healthpack.pharmacy.mapper;

import com.yahyaelomari.healthpack.pharmacy.api.dto.DispenseResponse;
import com.yahyaelomari.healthpack.pharmacy.api.dto.InteractionResponse;
import com.yahyaelomari.healthpack.pharmacy.api.dto.IssuedPrescriptionResponse;
import com.yahyaelomari.healthpack.pharmacy.api.dto.PrescriptionResponse;
import com.yahyaelomari.healthpack.pharmacy.domain.Dispense;
import com.yahyaelomari.healthpack.pharmacy.domain.Prescription;
import java.util.List;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface PrescriptionMapper {

    PrescriptionResponse toResponse(Prescription prescription);

    IssuedPrescriptionResponse toIssued(Prescription prescription, List<InteractionResponse> warnings);

    DispenseResponse toResponse(Dispense dispense);
}
