package com.course_aura_hub.file.storage;

import com.course_aura_hub.common.exception.ServiceUnavailableException;
import com.course_aura_hub.common.resilience.CircuitBreaker;
import com.course_aura_hub.common.resilience.CircuitOpenException;
import com.course_aura_hub.file.config.StorageProperties;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.exception.SdkServiceException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.core.sync.ResponseTransformer;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;
import java.util.function.Supplier;

public class S3ObjectStore implements ObjectStore, AutoCloseable {

    private static final int NOT_FOUND = 404;

    private final String bucket;
    private final S3Client client;
    // Signed for the address browsers use, which can differ from the one the backend calls
    private final S3Presigner presigner;
    // Fails fast while storage keeps failing, instead of every request waiting out the SDK's timeouts
    private final CircuitBreaker breaker;

    public S3ObjectStore(StorageProperties properties, CircuitBreaker breaker) {
        this.breaker = breaker;
        this.bucket = properties.bucket();
        Region region = Region.of(properties.region());
        StaticCredentialsProvider credentials = StaticCredentialsProvider.create(
                AwsBasicCredentials.create(properties.accessKey(), properties.secretKey()));
        // MinIO serves buckets by path, not by subdomain
        S3Configuration pathStyle = S3Configuration.builder().pathStyleAccessEnabled(true).build();

        this.client = S3Client.builder()
                .endpointOverride(URI.create(properties.endpoint()))
                .region(region)
                .credentialsProvider(credentials)
                .serviceConfiguration(pathStyle)
                .build();
        this.presigner = S3Presigner.builder()
                .endpointOverride(URI.create(properties.browserEndpoint()))
                .region(region)
                .credentialsProvider(credentials)
                .serviceConfiguration(pathStyle)
                .build();
    }

    @Override
    public String presignUpload(String key, String contentType, long size, Duration ttl) {
        PutObjectRequest upload = PutObjectRequest.builder()
                .bucket(bucket)
                .key(key)
                .contentType(contentType)
                .contentLength(size)
                .build();
        return call(() -> presigner
                .presignPutObject(request -> request.signatureDuration(ttl).putObjectRequest(upload))
                .url().toString());
    }

    @Override
    public String presignDownload(String key, Duration ttl) {
        GetObjectRequest download = GetObjectRequest.builder().bucket(bucket).key(key).build();
        return call(() -> presigner
                .presignGetObject(request -> request.signatureDuration(ttl).getObjectRequest(download))
                .url().toString());
    }

    @Override
    public String presignDownload(String key, Duration ttl, String fileName) {
        GetObjectRequest download = GetObjectRequest.builder().bucket(bucket).key(key)
                .responseContentDisposition(attachmentDisposition(fileName))
                .build();
        return call(() -> presigner
                .presignGetObject(request -> request.signatureDuration(ttl).getObjectRequest(download))
                .url().toString());
    }

    /** "attachment" with the name twice: a plain ASCII one for old browsers, and the exact one (RFC 5987). */
    static String attachmentDisposition(String fileName) {
        String name = fileName == null || fileName.isBlank() ? "download" : fileName;
        String ascii = name.replaceAll("[^\\x20-\\x7E]|[\"\\\\]", "_");
        String encoded = URLEncoder.encode(name, StandardCharsets.UTF_8).replace("+", "%20");
        return "attachment; filename=\"" + ascii + "\"; filename*=UTF-8''" + encoded;
    }

    @Override
    public Optional<Long> size(String key) {
        return call(() -> {
            try {
                return Optional.of(client.headObject(request -> request.bucket(bucket).key(key)).contentLength());
            } catch (S3Exception ex) {
                if (ex.statusCode() == NOT_FOUND) {
                    return Optional.empty();
                }
                throw ex;
            }
        });
    }

    @Override
    public InputStream open(String key) {
        return call(() -> client.getObject(request -> request.bucket(bucket).key(key)));
    }

    @Override
    public byte[] readStart(String key, int length) {
        return call(() -> client.getObjectAsBytes(request -> request
                .bucket(bucket)
                .key(key)
                .range("bytes=0-" + (length - 1))).asByteArray());
    }

    @Override
    public void move(String fromKey, String toKey) {
        copy(fromKey, toKey);
        delete(fromKey);
    }

    @Override
    public void copy(String fromKey, String toKey) {
        call(() -> client.copyObject(request -> request
                .sourceBucket(bucket)
                .sourceKey(fromKey)
                .destinationBucket(bucket)
                .destinationKey(toKey)));
    }

    @Override
    public byte[] read(String key, int maxBytes) {
        long size = size(key).orElseThrow(() -> new ServiceUnavailableException("File not found in storage"));
        if (size > maxBytes) {
            throw new ServiceUnavailableException("File is too large to read");
        }
        return call(() -> client.getObjectAsBytes(request -> request.bucket(bucket).key(key)).asByteArray());
    }

    @Override
    public void download(String key, Path target) {
        call(() -> client.getObject(request -> request.bucket(bucket).key(key), ResponseTransformer.toFile(target)));
    }

    @Override
    public void upload(String key, Path source, String contentType) {
        call(() -> client.putObject(request -> request.bucket(bucket).key(key).contentType(contentType),
                RequestBody.fromFile(source)));
    }

    @Override
    public void delete(String key) {
        call(() -> client.deleteObject(request -> request.bucket(bucket).key(key)));
    }

    @Override
    public void close() {
        client.close();
        presigner.close();
    }

    private <T> T call(Supplier<T> operation) {
        if (!breaker.tryAcquire()) {
            throw new CircuitOpenException(breaker.name(), "File storage is unavailable. Please try again in a minute.");
        }
        try {
            T result = operation.get();
            breaker.recordSuccess();
            return result;
        } catch (SdkException ex) {
            if (isOutage(ex)) {
                breaker.recordFailure();
            } else {
                breaker.recordSuccess();
            }
            throw new ServiceUnavailableException("File storage is unavailable. Please try again.", ex);
        } catch (RuntimeException ex) {
            breaker.recordSuccess();
            throw ex;
        }
    }

    /** No connection, a timeout or a 5xx; a 4xx such as a missing object is an answer, not an outage. */
    private static boolean isOutage(SdkException ex) {
        return !(ex instanceof SdkServiceException service) || service.statusCode() >= 500;
    }
}
