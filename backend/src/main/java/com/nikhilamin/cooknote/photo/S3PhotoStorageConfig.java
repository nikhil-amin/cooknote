package com.nikhilamin.cooknote.photo;

import java.net.URI;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

/**
 * The S3 client, built only when photos are stored in S3. Credentials come from the AWS default
 * chain (in production the {@code AWS_ACCESS_KEY_ID} and {@code AWS_SECRET_ACCESS_KEY} variables),
 * and are never read or logged here. The client is closed when the application stops.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "cooknote.photos.storage", havingValue = "s3")
class S3PhotoStorageConfig {

    @Bean(destroyMethod = "close")
    S3Client photoS3Client(PhotoStorageProperties properties) {
        PhotoStorageProperties.S3 s3 = properties.s3();
        var builder = S3Client.builder()
                .httpClientBuilder(UrlConnectionHttpClient.builder())
                .region(Region.of(s3.region()));
        if (s3.hasEndpoint()) {
            // A local look-alike used by tests: it needs the bucket in the path, not the host name.
            builder.endpointOverride(URI.create(s3.endpoint())).forcePathStyle(true);
        }
        return builder.build();
    }
}
