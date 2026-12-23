package com.yahyaelomari.healthpack.notification.service;

import com.yahyaelomari.healthpack.notification.domain.Channel;
import com.yahyaelomari.healthpack.notification.domain.NotificationPreference;
import com.yahyaelomari.healthpack.notification.domain.NotificationRequest;
import com.yahyaelomari.healthpack.notification.grpc.Contact;

/** One way to reach somebody. {@link Delivery} tries each of them for every message. */
public interface ChannelSender {

    Channel channel();

    /** Whether the recipient has asked to be reached this way, or at least has not said no. */
    boolean isWanted(NotificationRequest request, NotificationPreference preference);

    /**
     * Any exception but this one means that trying again later may help.
     *
     * @throws com.yahyaelomari.healthpack.notification.exception.NoAddressException when there is nowhere to send it to
     */
    void send(NotificationRequest request, Contact contact);
}
