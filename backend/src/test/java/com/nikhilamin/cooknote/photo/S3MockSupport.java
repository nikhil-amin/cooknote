package com.nikhilamin.cooknote.photo;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

/**
 * A local look-alike of S3 (Adobe's S3Mock, pinned to one version) for the S3 photo tests. One
 * container is shared by every test class in the JVM; each class makes a bucket of its own. Nothing
 * here reaches AWS.
 */
public final class S3MockSupport {

    static final String IMAGE = "adobe/s3mock:5.2.3";
    static final String REGION = "us-east-1";

    private static final GenericContainer<?> CONTAINER = new GenericContainer<>(IMAGE)
            .withExposedPorts(9090)
            .withEnv("COM_ADOBE_TESTING_S3MOCK_STORE_REGION", REGION)
            .waitingFor(Wait.forLogMessage(".*Started S3MockApplication.*", 1));

    static {
        // The AWS default credential chain reads these system properties; S3Mock accepts any key.
        System.setProperty("aws.accessKeyId", "test-access-key");
        System.setProperty("aws.secretAccessKey", "test-secret-key");
    }

    private S3MockSupport() {}

    /** The address of the container, started on first use. */
    public static synchronized String endpoint() {
        if (!CONTAINER.isRunning()) {
            CONTAINER.start();
        }
        return "http://" + CONTAINER.getHost() + ":" + CONTAINER.getMappedPort(9090);
    }

    /** A client for the container, the way the application's own client is built. */
    public static S3Client client() {
        return S3Client.builder()
                .httpClientBuilder(UrlConnectionHttpClient.builder())
                .region(Region.of(REGION))
                .endpointOverride(URI.create(endpoint()))
                .forcePathStyle(true)
                .build();
    }

    /** Makes a new, empty bucket with a name no other test uses. */
    public static String newBucket(S3Client client) {
        String bucket = "photos-" + UUID.randomUUID().toString().substring(0, 12);
        client.createBucket(CreateBucketRequest.builder().bucket(bucket).build());
        return bucket;
    }

    /** Every key in the bucket under a prefix. */
    public static List<String> keys(S3Client client, String bucket, String prefix) {
        List<String> keys = new ArrayList<>();
        client.listObjectsV2Paginator(ListObjectsV2Request.builder()
                        .bucket(bucket)
                        .prefix(prefix)
                        .build())
                .contents()
                .forEach(object -> keys.add(object.key()));
        return keys.stream().sorted().toList();
    }

    public static void put(S3Client client, String bucket, String key, byte[] bytes) {
        client.putObject(PutObjectRequest.builder().bucket(bucket).key(key).build(), RequestBody.fromBytes(bytes));
    }
}
