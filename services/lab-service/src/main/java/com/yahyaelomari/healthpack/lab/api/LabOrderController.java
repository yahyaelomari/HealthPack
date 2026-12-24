package com.yahyaelomari.healthpack.lab.api;

import com.yahyaelomari.healthpack.common.security.PatientAccess;
import com.yahyaelomari.healthpack.common.security.Roles;
import com.yahyaelomari.healthpack.lab.api.dto.CancelLabOrderRequest;
import com.yahyaelomari.healthpack.lab.api.dto.LabOrderResponse;
import com.yahyaelomari.healthpack.lab.api.dto.LabResultResponse;
import com.yahyaelomari.healthpack.lab.api.dto.PlaceLabOrderRequest;
import com.yahyaelomari.healthpack.lab.domain.OrderStatus;
import com.yahyaelomari.healthpack.lab.exception.LabOrderNotFoundException;
import com.yahyaelomari.healthpack.lab.service.LabOrderService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/lab-orders")
@RequiredArgsConstructor
public class LabOrderController {

    private final LabOrderService labOrders;
    private final PatientAccess patientAccess;

    @PostMapping
    public ResponseEntity<LabOrderResponse> place(@Valid @RequestBody PlaceLabOrderRequest request) {
        LabOrderResponse order = labOrders.place(request);
        return ResponseEntity.created(URI.create("/api/v1/lab-orders/" + order.id()))
                .body(order);
    }

    @GetMapping("/{id}")
    public LabOrderResponse findById(@PathVariable UUID id) {
        return findIfAllowed(id);
    }

    /** What the laboratory measured. An empty list means that the order still waits. */
    @GetMapping("/{id}/results")
    public List<LabResultResponse> resultsOf(@PathVariable UUID id) {
        findIfAllowed(id);
        return labOrders.resultsOf(id);
    }

    @GetMapping
    public Page<LabOrderResponse> findByPatient(
            @RequestParam UUID patientId,
            @RequestParam(name = "status", defaultValue = "") Set<OrderStatus> statuses,
            @ParameterObject
                    @PageableDefault(
                            size = 20,
                            sort = {"orderedAt", "id"},
                            direction = Sort.Direction.DESC)
                    Pageable pageable) {
        patientAccess.check(patientId, Roles.PRACTITIONER);
        return labOrders.ofPatient(patientId, statuses, pageable);
    }

    @PostMapping("/{id}/cancel")
    public LabOrderResponse cancel(@PathVariable UUID id, @Valid @RequestBody CancelLabOrderRequest request) {
        return labOrders.cancel(id, request.reason());
    }

    /** Someone else's order looks exactly like one that doesn't exist. */
    private LabOrderResponse findIfAllowed(UUID id) {
        LabOrderResponse order = labOrders.findById(id);
        if (!patientAccess.allows(order.patientId(), Roles.PRACTITIONER)) {
            throw new LabOrderNotFoundException(id);
        }
        return order;
    }
}
