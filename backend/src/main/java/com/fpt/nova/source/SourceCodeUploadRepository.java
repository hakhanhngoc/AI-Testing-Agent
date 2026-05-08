package com.fpt.nova.source;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface SourceCodeUploadRepository extends JpaRepository<SourceCodeUpload, UUID> {
    Optional<SourceCodeUpload> findTopByOrderByUploadedAtDesc();
}
