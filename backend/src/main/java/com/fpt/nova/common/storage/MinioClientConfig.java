package com.fpt.nova.common.storage;

import com.fpt.nova.common.config.NovaProperties;
import io.minio.BucketExistsArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;

@Slf4j
@Configuration
@RequiredArgsConstructor
public class MinioClientConfig {

    private final NovaProperties props;

    @Bean
    public MinioClient minioClient() {
        var cfg = props.getMinio();
        return MinioClient.builder()
                .endpoint(cfg.getEndpoint())
                .credentials(cfg.getAccessKey(), cfg.getSecretKey())
                .build();
    }

    /** Best-effort bucket provisioning at startup so dev without minio-init still works. */
    @EventListener(ApplicationReadyEvent.class)
    public void ensureBuckets() {
        var client = minioClient();
        var cfg = props.getMinio();
        for (String bucket : new String[]{cfg.getBucketUploads(), cfg.getBucketArtifacts()}) {
            try {
                boolean exists = client.bucketExists(BucketExistsArgs.builder().bucket(bucket).build());
                if (!exists) {
                    client.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
                    log.info("MinIO bucket created: {}", bucket);
                } else {
                    log.debug("MinIO bucket already exists: {}", bucket);
                }
            } catch (Exception e) {
                log.warn("MinIO bucket check/create failed for {}: {}", bucket, e.getMessage());
            }
        }
    }
}
