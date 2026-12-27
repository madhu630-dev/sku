package com.cbsm.skuassigner;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "rename_batches")
public class RenameBatch {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 30)
    private String operationType;

    @Column(length = 500)
    private String sourceFolder;

    @Column(length = 500)
    private String targetFolder;

    @Column(nullable = false)
    private int totalItems;

    @Column(nullable = false, length = 30)
    private String status = "PREVIEW";

    @Column(length = 500)
    private String backupPath;

    @Column(columnDefinition = "TEXT")
    private String manifestJson;

    @Column(length = 100)
    private String performedByUser = "Store Staff";

    private Instant createdAt = Instant.now();
    private Instant undoneAt;

    public Long getId() { return id; }
    public String getOperationType() { return operationType; }
    public void setOperationType(String operationType) { this.operationType = operationType; }
    public String getSourceFolder() { return sourceFolder; }
    public void setSourceFolder(String sourceFolder) { this.sourceFolder = sourceFolder; }
    public String getTargetFolder() { return targetFolder; }
    public void setTargetFolder(String targetFolder) { this.targetFolder = targetFolder; }
    public int getTotalItems() { return totalItems; }
    public void setTotalItems(int totalItems) { this.totalItems = totalItems; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getBackupPath() { return backupPath; }
    public void setBackupPath(String backupPath) { this.backupPath = backupPath; }
    public String getManifestJson() { return manifestJson; }
    public void setManifestJson(String manifestJson) { this.manifestJson = manifestJson; }
    public String getPerformedByUser() { return performedByUser; }
    public void setPerformedByUser(String performedByUser) { this.performedByUser = performedByUser; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUndoneAt() { return undoneAt; }
    public void setUndoneAt(Instant undoneAt) { this.undoneAt = undoneAt; }
}
