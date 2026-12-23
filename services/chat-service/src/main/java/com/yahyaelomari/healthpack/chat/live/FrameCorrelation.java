package com.yahyaelomari.healthpack.chat.live;

import com.yahyaelomari.healthpack.common.correlation.CorrelationId;
import org.slf4j.MDC;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageHandler;
import org.springframework.messaging.support.ExecutorChannelInterceptor;
import org.springframework.stereotype.Component;

/** Gives every frame a correlation ID of its own, as CorrelationIdFilter does for a REST request. */
@Component
public class FrameCorrelation implements ExecutorChannelInterceptor {

    @Override
    public Message<?> beforeHandle(Message<?> message, MessageChannel channel, MessageHandler handler) {
        MDC.put(CorrelationId.LOG_KEY, CorrelationId.acceptOrCreate(null));
        return message;
    }

    @Override
    public void afterMessageHandled(
            Message<?> message, MessageChannel channel, MessageHandler handler, Exception problem) {
        MDC.remove(CorrelationId.LOG_KEY);
    }
}
