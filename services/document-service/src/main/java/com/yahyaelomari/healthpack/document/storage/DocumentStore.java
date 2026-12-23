package com.yahyaelomari.healthpack.document.storage;

import com.yahyaelomari.healthpack.document.config.StorageProperties;
import java.util.HexFormat;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.BucketAlreadyOwnedByYouException;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Object;
import software.amazon.awssdk.utils.BinaryUtils;

/** The files, in object storage. What they are and whose they are is in the database. */
@Component
@RequiredArgsConstructor
public class DocumentStore {

    private final S3Client s3;
    private final StorageProperties storage;

    /** @param sha256 the file's fingerprint in hex. The storage refuses a file that arrives with another one */
    public void put(String key, byte[] pdf, String sha256) {
        PutObjectRequest request = PutObjectRequest.builder()
                .bucket(storage.bucket())
                .key(key)
                .contentType("application/pdf")
                .checksumSHA256(BinaryUtils.toBase64(HexFormat.of().parseHex(sha256)))
                .build();
        try {
            s3.putObject(request, RequestBody.fromBytes(pdf));
        } catch (NoSuchBucketException e) {
            createBucket(); // a new installation
            s3.putObject(request, RequestBody.fromBytes(pdf));
        }
    }

    /** @param prefix what the names of the files to look at start with */
    public void deleteAllExcept(String key, String prefix) {
        s3.listObjectsV2Paginator(request -> request.bucket(storage.bucket()).prefix(prefix)).contents().stream()
                .map(S3Object::key)
                .filter(other -> !other.equals(key))
                .forEach(other -> s3.deleteObject(
                        request -> request.bucket(storage.bucket()).key(other)));
    }

    private void createBucket() {
        try {
            s3.createBucket(request -> request.bucket(storage.bucket()));
        } catch (BucketAlreadyOwnedByYouException e) {
            // Another copy of this service was faster
        }
    }
}
