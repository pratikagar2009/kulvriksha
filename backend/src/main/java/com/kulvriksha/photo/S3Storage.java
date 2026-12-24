package com.kulvriksha.photo;

import com.kulvriksha.common.ApiException;
import com.kulvriksha.config.AppProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;

/** Any S3-compatible service: Backblaze B2, Cloudflare R2, AWS S3, MinIO. The bucket stays private. */
@Slf4j
@Service
@ConditionalOnProperty(name = "app.storage.provider", havingValue = "s3")
public class S3Storage implements StorageService {
    private final S3Client s3;
    private final String bucket;

    public S3Storage(AppProperties props) {
        var c = props.storage();
        this.bucket = c.s3Bucket();
        this.s3 = S3Client.builder()
                .endpointOverride(URI.create(c.s3Endpoint()))
                .region(Region.of(c.s3Region()))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(c.s3AccessKeyId(), c.s3SecretAccessKey())))
                .forcePathStyle(true)
                // The SDK's newer default checksums are not accepted by every S3-compatible service.
                .requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
                .responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED)
                .httpClientBuilder(UrlConnectionHttpClient.builder())
                .build();
    }

    @Override
    public String save(InputStream in, String ext, String contentType) throws IOException {
        String key = StorageService.newKey(ext);
        byte[] bytes = in.readAllBytes(); // uploads are capped at 10 MB
        try {
            s3.putObject(b -> b.bucket(bucket).key(key).contentType(contentType), RequestBody.fromBytes(bytes));
        } catch (SdkException e) {
            throw unavailable("save", e);
        }
        return key;
    }

    @Override
    public Resource load(String key) {
        try {
            return new InputStreamResource(s3.getObject(b -> b.bucket(bucket).key(key)));
        } catch (NoSuchKeyException e) {
            throw ApiException.notFound("Photo");
        } catch (SdkException e) {
            throw unavailable("load", e);
        }
    }

    @Override
    public void delete(String key) {
        try {
            s3.deleteObject(b -> b.bucket(bucket).key(key));
        } catch (SdkException e) {
            log.warn("Could not delete {}: {}", key, e.getMessage());
        }
    }

    private static ApiException unavailable(String action, SdkException e) {
        log.error("Photo storage could not {}: {}", action, e.getMessage());
        return new ApiException(HttpStatus.BAD_GATEWAY, "STORAGE_FAILED", "Photo storage is not responding. Please try again.");
    }
}
