package com.yahyaelomari.healthpack.document.event;

import com.yahyaelomari.healthpack.common.correlation.CorrelationId;
import com.yahyaelomari.healthpack.document.config.RabbitConfig;
import com.yahyaelomari.healthpack.document.service.DocumentMaker;
import lombok.RequiredArgsConstructor;
import org.slf4j.MDC;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

/** Takes commands off the queue. Every copy of this service does, so more copies make more documents. */
@Component
@RequiredArgsConstructor
public class RenderPdfListener {

    private final DocumentMaker maker;

    @RabbitListener(queues = RabbitConfig.RENDER)
    public void onCommand(
            RenderPdf command, @Header(name = CorrelationId.HEADER, required = false) String correlationId) {
        try (MDC.MDCCloseable ignored = CorrelationId.open(CorrelationId.acceptOrCreate(correlationId))) {
            maker.make(command);
        }
    }
}
