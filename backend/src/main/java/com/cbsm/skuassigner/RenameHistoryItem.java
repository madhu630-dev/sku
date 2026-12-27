package com.cbsm.skuassigner;

import jakarta.persistence.*;

@Entity
@Table(name = "rename_history_items")
public class RenameHistoryItem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long batchId;

    @Column(length = 600)
    private String oldFullPath;

    @Column(length = 600)
    private String newFullPath;

    @Column(nullable = false, length = 500)
    private String oldFolder;

    @Column(nullable = false, length = 500)
    private String newFolder;

    @Column(nullable = false, length = 255)
    private String oldFilename;

    @Column(nullable = false, length = 255)
    private String newFilename;

    @Column(length = 80)
    private String oldSku;

    @Column(length = 80)
    private String newSku;

    @Column(length = 64)
    private String checksumSha256;

    @Column(nullable = false, length = 30)
    private String validationStatus = "VALID";

    @Column(length = 30)
    private String stepStatus = "PENDING";

    @Column(nullable = false)
    private boolean undone = false;

    public Long getId() { return id; }
    public Long getBatchId() { return batchId; }
    public void setBatchId(Long batchId) { this.batchId = batchId; }
    public String getOldFullPath() { return oldFullPath; }
    public void setOldFullPath(String oldFullPath) { this.oldFullPath = oldFullPath; }
    public String getNewFullPath() { return newFullPath; }
    public void setNewFullPath(String newFullPath) { this.newFullPath = newFullPath; }
    public String getOldFolder() { return oldFolder; }
    public void setOldFolder(String oldFolder) { this.oldFolder = oldFolder; }
    public String getNewFolder() { return newFolder; }
    public void setNewFolder(String newFolder) { this.newFolder = newFolder; }
    public String getOldFilename() { return oldFilename; }
    public void setOldFilename(String oldFilename) { this.oldFilename = oldFilename; }
    public String getNewFilename() { return newFilename; }
    public void setNewFilename(String newFilename) { this.newFilename = newFilename; }
    public String getOldSku() { return oldSku; }
    public void setOldSku(String oldSku) { this.oldSku = oldSku; }
    public String getNewSku() { return newSku; }
    public void setNewSku(String newSku) { this.newSku = newSku; }
    public String getChecksumSha256() { return checksumSha256; }
    public void setChecksumSha256(String checksumSha256) { this.checksumSha256 = checksumSha256; }
    public String getValidationStatus() { return validationStatus; }
    public void setValidationStatus(String validationStatus) { this.validationStatus = validationStatus; }
    public String getStepStatus() { return stepStatus; }
    public void setStepStatus(String stepStatus) { this.stepStatus = stepStatus; }
    public boolean isUndone() { return undone; }
    public void setUndone(boolean undone) { this.undone = undone; }
}
