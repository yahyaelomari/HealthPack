package com.yahyaelomari.healthpack.notification.service;

import com.yahyaelomari.healthpack.notification.exception.ChannelFailedException;
import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import org.springframework.stereotype.Component;

/** Calls to services outside HealthPack. They have a time limit, and a redirect is never followed. */
@Component
public class OutgoingHttp {

    private static final Duration PATIENCE = Duration.ofSeconds(5);

    private final HttpClient client =
            HttpClient.newBuilder().connectTimeout(PATIENCE).build();

    /** @return the status only: an error's text can quote the number or the address it was for */
    public int send(HttpRequest.Builder request) {
        try {
            return client.send(request.timeout(PATIENCE).build(), BodyHandlers.discarding())
                    .statusCode();
        } catch (IOException e) {
            throw new ChannelFailedException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ChannelFailedException(e);
        }
    }
}
