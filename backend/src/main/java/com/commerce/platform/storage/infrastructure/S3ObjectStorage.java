package com.commerce.platform.storage.infrastructure;

import com.commerce.platform.storage.ObjectNotFoundException;
import com.commerce.platform.storage.ObjectStorage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.*;

import java.net.URI;

@Component
class S3ObjectStorage implements ObjectStorage {

    private final S3Client s3;
    private final String bucket;
    private final boolean createBucket;
    private volatile boolean bucketReady;

    S3ObjectStorage(@Value("${app.storage.endpoint}") String endpoint,
                    @Value("${app.storage.region}") String region,
                    @Value("${app.storage.bucket}") String bucket,
                    @Value("${app.storage.access-key}") String accessKey,
                    @Value("${app.storage.secret-key}") String secretKey,
                    @Value("${app.storage.create-bucket}") boolean createBucket) {
        this.bucket = bucket;
        this.createBucket = createBucket;
        // İstemci oluşturmak bağlantı kurmaz: depolama kapalı olsa da uygulama açılır, yalnızca belge işlemleri hata verir.
        this.s3 = S3Client.builder()
            .endpointOverride(URI.create(endpoint))
            .region(Region.of(region))
            .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(accessKey, secretKey)))
            .forcePathStyle(true) // MinIO için gerekli
            .build();
    }

    @Override
    public void put(String key, byte[] content, String contentType) {
        ensureBucket();
        s3.putObject(PutObjectRequest.builder().bucket(bucket).key(key).contentType(contentType).build(),
            RequestBody.fromBytes(content));
    }

    @Override
    public StoredObject get(String key) {
        try {
            ResponseBytes<GetObjectResponse> r = s3.getObjectAsBytes(GetObjectRequest.builder().bucket(bucket).key(key).build());
            return new StoredObject(r.asByteArray(), r.response().contentType());
        } catch (NoSuchKeyException e) {
            throw new ObjectNotFoundException(key);
        }
    }

    @Override
    public void delete(String key) {
        s3.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(key).build());
    }

    /** Yalnızca yerel/geliştirme için: bucket yoksa ilk yazmada oluşturur. */
    private void ensureBucket() {
        if (!createBucket || bucketReady) {
            return;
        }
        try {
            s3.headBucket(HeadBucketRequest.builder().bucket(bucket).build());
        } catch (S3Exception e) {
            if (e.statusCode() != 404) {
                throw e;
            }
            s3.createBucket(CreateBucketRequest.builder().bucket(bucket).build());
        }
        bucketReady = true;
    }
}
