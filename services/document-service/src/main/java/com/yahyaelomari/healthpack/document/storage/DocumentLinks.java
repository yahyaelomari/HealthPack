package com.yahyaelomari.healthpack.document.storage;

import com.yahyaelomari.healthpack.document.api.dto.DownloadLink;
import com.yahyaelomari.healthpack.document.config.StorageProperties;
import com.yahyaelomari.healthpack.document.domain.StoredDocument;
import java.net.URI;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.PresignedGetObjectRequest;

/**
 * Links that open one file for a few minutes. The browser fetches the file from the storage itself, so big
 * files don't pass through this service. Whoever has the link can use it, which is why it is short-lived.
 */
@Component
@RequiredArgsConstructor
public class DocumentLinks {

    private final S3Presigner presigner;
    private final StorageProperties storage;

    public DownloadLink to(StoredDocument document) {
        String name = document.getType().getTemplate() + ".pdf";
        PresignedGetObjectRequest link =
                presigner.presignGetObject(request -> request.signatureDuration(storage.linkLifetime())
                        .getObjectRequest(file -> file.bucket(storage.bucket())
                                .key(document.getObjectKey())
                                .responseContentType("application/pdf")
                                .responseContentDisposition("attachment; filename=\"" + name + "\"")
                                .responseCacheControl("private, no-store")));
        return new DownloadLink(URI.create(link.url().toString()), link.expiration());
    }
}
