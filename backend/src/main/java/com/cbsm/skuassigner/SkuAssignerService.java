package com.cbsm.skuassigner;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.*;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;
import java.util.stream.Stream;

@Service
public class SkuAssignerService {

    private static final String KEY_CATALOG_ROOT = "sku_studio.catalog_root";
    private static final Set<String> IMAGE_EXTS = Set.of("png", "jpg", "jpeg", "webp");

    private final RenameBatchRepository batchRepo;
    private final RenameHistoryItemRepository itemRepo;
    private final AppSettingRepository settingRepo;
    private final NamingTemplateRepository templateRepo;
    private final FolderIntelligenceService intelligenceService;
    private final ObjectMapper objectMapper;
    private final Path storageRoot;

    public SkuAssignerService(
            RenameBatchRepository batchRepo,
            RenameHistoryItemRepository itemRepo,
            AppSettingRepository settingRepo,
            NamingTemplateRepository templateRepo,
            FolderIntelligenceService intelligenceService,
            ObjectMapper objectMapper,
            @Value("${skuassigner.storage-root:./storage}") String storageRoot) {
        this.batchRepo = batchRepo;
        this.itemRepo = itemRepo;
        this.settingRepo = settingRepo;
        this.templateRepo = templateRepo;
        this.intelligenceService = intelligenceService;
        this.objectMapper = objectMapper;
        this.storageRoot = Path.of(storageRoot).toAbsolutePath().normalize();
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void markInterruptedOnStartup() {
        for (RenameBatch b : batchRepo.findByStatus("IN_PROGRESS")) {
            b.setStatus("INTERRUPTED");
            batchRepo.save(b);
        }
    }

    public Path getCatalogRoot() {
        String configured = settingRepo.findBySettingKey(KEY_CATALOG_ROOT)
                .map(AppSetting::getSettingValue)
                .orElse(storageRoot.resolve("catalog").toString());
        Path root = Path.of(configured).toAbsolutePath().normalize();
        try {
            Files.createDirectories(root);
        } catch (IOException ignored) {
        }
        return root;
    }

    @Transactional
    public Path updateCatalogRoot(String newRootPath) {
        if (newRootPath == null || newRootPath.isBlank()) {
            throw new IllegalArgumentException("Main folder path cannot be empty.");
        }
        Path candidate = Path.of(newRootPath.trim()).toAbsolutePath().normalize();
        if (!Files.exists(candidate) || !Files.isDirectory(candidate)) {
            throw new IllegalArgumentException("Directory does not exist: " + candidate);
        }
        AppSetting setting = settingRepo.findBySettingKey(KEY_CATALOG_ROOT)
                .orElseGet(() -> {
                    AppSetting s = new AppSetting();
                    s.setSettingKey(KEY_CATALOG_ROOT);
                    return s;
                });
        setting.setSettingValue(candidate.toString());
        settingRepo.save(setting);
        return candidate;
    }

    public FolderIntelligenceService.DetectionReport detectCatalog(String selectedCategory) {
        return intelligenceService.analyzeCatalog(getCatalogRoot(), selectedCategory);
    }

    public ExplorerListing exploreFolder(String relPath, String query) {
        Path root = getCatalogRoot();
        String clean = (relPath == null) ? "" : relPath.replace('\\', '/').replaceAll("^/+|/+$", "");
        Path dir = clean.isEmpty() ? root : safeResolve(root, clean);
        if (!Files.isDirectory(dir)) {
            throw new IllegalArgumentException("Folder not found: " + clean);
        }

        List<String> subfolders = new ArrayList<>();
        List<ExplorerFile> files = new ArrayList<>();
        String qLower = query != null ? query.trim().toLowerCase(Locale.ROOT) : "";

        try (Stream<Path> s = Files.list(dir)) {
            for (Path p : s.sorted().toList()) {
                String name = p.getFileName().toString();
                if (!qLower.isEmpty() && !name.toLowerCase(Locale.ROOT).contains(qLower)) {
                    continue;
                }
                String rel = root.relativize(p).toString().replace('\\', '/');
                if (Files.isDirectory(p)) {
                    subfolders.add(rel);
                } else if (Files.isRegularFile(p)) {
                    files.add(new ExplorerFile(
                            name,
                            rel,
                            Files.size(p),
                            isAllowedImage(name),
                            intelligenceService.extractBaseSku(name)
                    ));
                }
            }
        } catch (IOException e) {
            throw new IllegalArgumentException("Failed to browse folder: " + e.getMessage());
        }

        return new ExplorerListing(root.toString(), clean, subfolders, files);
    }

    public Path resolveSafeFile(String relPath) {
        Path root = getCatalogRoot();
        Path resolved = safeResolve(root, relPath.replace('\\', '/').replaceAll("^/+", ""));
        if (!Files.isRegularFile(resolved)) {
            throw new IllegalArgumentException("File not found: " + relPath);
        }
        return resolved;
    }

    @Transactional
    public BatchDto previewImages(
            String opType,
            MultipartFile[] files,
            String mainCategory,
            String folderNumber,
            String productId,
            String colourCode,
            int startView,
            boolean includeOg,
            String performedBy) {
        if (files == null || files.length == 0) {
            throw new IllegalArgumentException("Please select at least one image.");
        }
        String cat = sanitizeToken(mainCategory);
        String folder = sanitizeToken(folderNumber);
        String prod = sanitizeToken(productId);
        String colour = (colourCode != null && !colourCode.isBlank()) ? sanitizeToken(colourCode) : null;
        if (prod.isEmpty()) {
            throw new IllegalArgumentException("Product identifier is required.");
        }

        Path root = getCatalogRoot();
        String rootLeaf = root.getFileName() != null ? root.getFileName().toString() : "";
        String relTarget;
        if (cat.isEmpty() && (folder.isEmpty() || folder.equalsIgnoreCase(rootLeaf))) {
            relTarget = "";
        } else if (cat.isEmpty()) {
            relTarget = folder;
        } else if (folder.isEmpty()) {
            relTarget = cat;
        } else {
            relTarget = cat + "/" + folder;
        }
        Path targetDir = relTarget.isEmpty() ? root : safeResolve(root, relTarget);

        RenameBatch batch = new RenameBatch();
        batch.setOperationType(opType);
        batch.setSourceFolder("UPLOAD_STAGING");
        batch.setTargetFolder(relTarget);
        batch.setTotalItems(files.length);
        batch.setStatus("PREVIEW");
        batch.setPerformedByUser(performedBy != null && !performedBy.isBlank() ? performedBy : "Store Staff");
        batch = batchRepo.save(batch);

        Path stagingDir = storageRoot.resolve("staging").resolve("batch_" + batch.getId());
        try {
            Files.createDirectories(stagingDir);
        } catch (IOException e) {
            throw new IllegalArgumentException("Failed to create staging directory.");
        }

        List<RenameHistoryItem> items = new ArrayList<>();
        Set<String> seen = new HashSet<>();

        // Strictly respect uploaded array order (user's drag-and-drop manual order)
        for (int i = 0; i < files.length; i++) {
            MultipartFile f = files[i];
            String origName = Path.of(Objects.requireNonNull(f.getOriginalFilename())).getFileName().toString();
            if (!isAllowedImage(origName)) {
                throw new IllegalArgumentException("Unsupported image type: " + origName);
            }
            // Preserve original extension by default (separate image processing handles format conversion)
            String origExt = getExtension(origName);
            boolean isOg = includeOg && (i == files.length - 1);
            String viewTag = isOg ? "OG" : "V" + (startView + i);
            String newBase = (colour != null) ? prod + "_" + viewTag + "_" + colour : prod + "_" + viewTag;
            String newName = newBase + "." + origExt;

            String sha;
            Path stagedPath = stagingDir.resolve(origName);
            try {
                byte[] bytes = f.getBytes();
                sha = sha256(bytes);
                Files.write(stagedPath, bytes);
            } catch (IOException e) {
                throw new IllegalArgumentException("Failed to stage " + origName);
            }

            boolean collision = !seen.add(newName.toLowerCase(Locale.ROOT)) || Files.exists(targetDir.resolve(newName));
            RenameHistoryItem item = new RenameHistoryItem();
            item.setBatchId(batch.getId());
            item.setOldFullPath(stagedPath.toString());
            item.setNewFullPath(targetDir.resolve(newName).toString());
            item.setOldFolder(stagingDir.toString());
            item.setNewFolder(relTarget);
            item.setOldFilename(origName);
            item.setNewFilename(newName);
            item.setOldSku(intelligenceService.extractBaseSku(origName));
            item.setNewSku(prod);
            item.setChecksumSha256(sha);
            item.setValidationStatus(collision ? "COLLISION" : "VALID");
            items.add(itemRepo.save(item));
        }

        return new BatchDto(batch, items);
    }

    @Transactional
    public BatchDto previewInPlaceFolderRename(
            String sourceFolderRel,
            String productId,
            String colourCode,
            int startView,
            boolean includeOg,
            String performedBy) {
        Path root = getCatalogRoot();
        String cleanRel = sourceFolderRel.replace('\\', '/').replaceAll("^/+|/+$", "");
        Path dir = safeResolve(root, cleanRel);
        if (!Files.isDirectory(dir)) {
            throw new IllegalArgumentException("Folder does not exist: " + cleanRel);
        }
        String prod = sanitizeToken(productId);
        String colour = (colourCode != null && !colourCode.isBlank()) ? sanitizeToken(colourCode) : null;
        if (prod.isEmpty()) {
            throw new IllegalArgumentException("Product identifier is required.");
        }

        List<Path> imageFiles = listSortedImages(dir);
        if (imageFiles.isEmpty()) {
            throw new IllegalArgumentException("No image files found in folder: " + cleanRel);
        }

        RenameBatch batch = new RenameBatch();
        batch.setOperationType("IN_PLACE_RENAME");
        batch.setSourceFolder(cleanRel);
        batch.setTargetFolder(cleanRel);
        batch.setTotalItems(imageFiles.size());
        batch.setStatus("PREVIEW");
        batch.setPerformedByUser(performedBy != null && !performedBy.isBlank() ? performedBy : "Store Staff");
        batch = batchRepo.save(batch);

        List<RenameHistoryItem> items = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < imageFiles.size(); i++) {
            Path file = imageFiles.get(i);
            String oldName = file.getFileName().toString();
            String ext = getExtension(oldName);
            boolean isOg = includeOg && (i == imageFiles.size() - 1);
            String viewTag = isOg ? "OG" : "V" + (startView + i);
            String newBase = (colour != null) ? prod + "_" + viewTag + "_" + colour : prod + "_" + viewTag;
            String newName = newBase + "." + ext;
            boolean collision = !seen.add(newName.toLowerCase(Locale.ROOT))
                    || (!oldName.equalsIgnoreCase(newName) && Files.exists(dir.resolve(newName)));

            RenameHistoryItem item = new RenameHistoryItem();
            item.setBatchId(batch.getId());
            item.setOldFullPath(file.toString());
            item.setNewFullPath(dir.resolve(newName).toString());
            item.setOldFolder(cleanRel);
            item.setNewFolder(cleanRel);
            item.setOldFilename(oldName);
            item.setNewFilename(newName);
            item.setOldSku(intelligenceService.extractBaseSku(oldName));
            item.setNewSku(prod);
            item.setValidationStatus(collision ? "COLLISION" : "VALID");
            items.add(itemRepo.save(item));
        }
        return new BatchDto(batch, items);
    }

    @Transactional
    public BatchDto previewSimpleRename(
            String sourceFolderRel,
            String prefix,
            String suffix,
            String findText,
            String replaceText,
            boolean addSequence,
            String performedBy) {
        Path root = getCatalogRoot();
        String cleanRel = sourceFolderRel.replace('\\', '/').replaceAll("^/+|/+$", "");
        Path dir = cleanRel.isEmpty() ? root : safeResolve(root, cleanRel);
        if (!Files.isDirectory(dir)) {
            throw new IllegalArgumentException("Folder does not exist: " + cleanRel);
        }

        List<Path> files;
        try (Stream<Path> s = Files.list(dir)) {
            files = s.filter(Files::isRegularFile).sorted().toList();
        } catch (IOException e) {
            throw new IllegalArgumentException("Failed to list folder: " + e.getMessage());
        }
        if (files.isEmpty()) {
            throw new IllegalArgumentException("No files found in folder: " + cleanRel);
        }

        RenameBatch batch = new RenameBatch();
        batch.setOperationType("SIMPLE_RENAME");
        batch.setSourceFolder(cleanRel);
        batch.setTargetFolder(cleanRel);
        batch.setTotalItems(files.size());
        batch.setStatus("PREVIEW");
        batch.setPerformedByUser(performedBy != null && !performedBy.isBlank() ? performedBy : "Store Staff");
        batch = batchRepo.save(batch);

        List<RenameHistoryItem> items = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < files.size(); i++) {
            Path file = files.get(i);
            String oldName = file.getFileName().toString();
            String ext = getExtension(oldName);
            String stem = stripExt(oldName);

            if (findText != null && !findText.isEmpty()) {
                stem = stem.replace(findText, replaceText != null ? replaceText : "");
            }
            if (prefix != null && !prefix.isEmpty()) {
                stem = prefix + stem;
            }
            if (suffix != null && !suffix.isEmpty()) {
                stem = stem + suffix;
            }
            if (addSequence) {
                stem = stem + "_" + (i + 1);
            }
            String newName = ext.isEmpty() ? stem : stem + "." + ext;
            boolean collision = !seen.add(newName.toLowerCase(Locale.ROOT))
                    || (!oldName.equalsIgnoreCase(newName) && Files.exists(dir.resolve(newName)));

            RenameHistoryItem item = new RenameHistoryItem();
            item.setBatchId(batch.getId());
            item.setOldFullPath(file.toString());
            item.setNewFullPath(dir.resolve(newName).toString());
            item.setOldFolder(cleanRel);
            item.setNewFolder(cleanRel);
            item.setOldFilename(oldName);
            item.setNewFilename(newName);
            item.setValidationStatus(collision ? "COLLISION" : "VALID");
            items.add(itemRepo.save(item));
        }
        return new BatchDto(batch, items);
    }

    @Transactional
    public BatchDto previewFolderRename(String oldFolderRel, String newFolderName, String performedBy) {
        Path root = getCatalogRoot();
        String cleanOld = oldFolderRel.replace('\\', '/').replaceAll("^/+|/+$", "");
        Path oldDir = safeResolve(root, cleanOld);
        if (!Files.isDirectory(oldDir)) {
            throw new IllegalArgumentException("Source folder does not exist: " + cleanOld);
        }
        String newLeaf = sanitizeToken(newFolderName);
        if (newLeaf.isEmpty()) {
            throw new IllegalArgumentException("New folder name is required.");
        }
        Path parent = oldDir.getParent();
        String parentRel = parent.equals(root) ? "" : root.relativize(parent).toString().replace('\\', '/') + "/";
        String cleanNewRel = parentRel + newLeaf;
        Path newDir = safeResolve(root, cleanNewRel);
        if (Files.exists(newDir) && !newDir.equals(oldDir)) {
            throw new IllegalArgumentException("Destination folder conflict: " + cleanNewRel + " already exists.");
        }

        String oldLeaf = oldDir.getFileName().toString();
        RenameBatch batch = new RenameBatch();
        batch.setOperationType("FOLDER_RENAME");
        batch.setSourceFolder(cleanOld);
        batch.setTargetFolder(cleanNewRel);
        batch.setStatus("PREVIEW");
        batch.setPerformedByUser(performedBy != null && !performedBy.isBlank() ? performedBy : "Store Staff");
        batch = batchRepo.save(batch);

        List<RenameHistoryItem> items = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        try (Stream<Path> s = Files.list(oldDir)) {
            for (Path file : s.filter(Files::isRegularFile).sorted().toList()) {
                String oldName = file.getFileName().toString();
                String newName = oldName;
                // Only update genuine SKU prefix matches (<OLD_FOLDER>_...), never blind substring replace
                if (oldName.toUpperCase(Locale.ROOT).startsWith(oldLeaf.toUpperCase(Locale.ROOT) + "_")) {
                    newName = newLeaf + oldName.substring(oldLeaf.length());
                }
                boolean collision = !seen.add(newName.toLowerCase(Locale.ROOT));
                RenameHistoryItem item = new RenameHistoryItem();
                item.setBatchId(batch.getId());
                item.setOldFullPath(file.toString());
                item.setNewFullPath(newDir.resolve(newName).toString());
                item.setOldFolder(cleanOld);
                item.setNewFolder(cleanNewRel);
                item.setOldFilename(oldName);
                item.setNewFilename(newName);
                item.setOldSku(intelligenceService.extractBaseSku(oldName));
                item.setNewSku(intelligenceService.extractBaseSku(newName));
                item.setValidationStatus(collision ? "COLLISION" : "VALID");
                items.add(itemRepo.save(item));
            }
        } catch (IOException e) {
            throw new IllegalArgumentException("Failed to scan folder: " + e.getMessage());
        }
        batch.setTotalItems(items.size());
        batch = batchRepo.save(batch);
        return new BatchDto(batch, items);
    }

    @Transactional
    public BatchDto overridePreviewItem(Long batchId, Long itemId, String newFilename) {
        RenameBatch batch = batchRepo.findById(batchId)
                .orElseThrow(() -> new IllegalArgumentException("Batch not found: " + batchId));
        RenameHistoryItem target = itemRepo.findById(itemId)
                .orElseThrow(() -> new IllegalArgumentException("Item not found: " + itemId));
        String safeName = Path.of(newFilename.trim()).getFileName().toString();
        target.setNewFilename(safeName);
        target.setNewSku(intelligenceService.extractBaseSku(safeName));
        Path targetDir = batch.getTargetFolder() == null || batch.getTargetFolder().isEmpty()
                ? getCatalogRoot()
                : safeResolve(getCatalogRoot(), batch.getTargetFolder());
        target.setNewFullPath(targetDir.resolve(safeName).toString());
        itemRepo.save(target);

        List<RenameHistoryItem> all = itemRepo.findByBatchIdOrderByIdAsc(batchId);
        Map<String, Integer> counts = new HashMap<>();
        for (RenameHistoryItem it : all) {
            counts.merge(it.getNewFilename().toLowerCase(Locale.ROOT), 1, Integer::sum);
        }
        for (RenameHistoryItem it : all) {
            boolean dupInBatch = counts.getOrDefault(it.getNewFilename().toLowerCase(Locale.ROOT), 0) > 1;
            boolean existsOnDisk = !"FOLDER_RENAME".equals(batch.getOperationType())
                    && !it.getOldFilename().equalsIgnoreCase(it.getNewFilename())
                    && Files.exists(targetDir.resolve(it.getNewFilename()));
            it.setValidationStatus((dupInBatch || existsOnDisk) ? "COLLISION" : "VALID");
            itemRepo.save(it);
        }
        return new BatchDto(batch, all);
    }

    @Transactional
    public BatchDto executeBatch(Long batchId) {
        RenameBatch batch = batchRepo.findById(batchId)
                .orElseThrow(() -> new IllegalArgumentException("Batch not found: " + batchId));
        if (!"PREVIEW".equals(batch.getStatus())) {
            throw new IllegalArgumentException("Batch #" + batchId + " is already " + batch.getStatus());
        }
        List<RenameHistoryItem> items = itemRepo.findByBatchIdOrderByIdAsc(batchId);
        if (items.stream().anyMatch(i -> !"VALID".equals(i.getValidationStatus()))) {
            throw new IllegalArgumentException("Resolve all collisions before applying.");
        }

        // External backup strictly outside the target catalog folder
        Path root = getCatalogRoot();
        Path backupDir = storageRoot.resolve("backups").resolve("batch_" + batchId);
        List<RenameHistoryItem> completedSteps = new ArrayList<>();

        try {
            Files.createDirectories(backupDir);
            batch.setBackupPath(backupDir.toString());
            batch.setStatus("IN_PROGRESS");
            batch.setManifestJson(objectMapper.writeValueAsString(items));
            batchRepo.save(batch);

            if ("FOLDER_RENAME".equals(batch.getOperationType())) {
                Path oldDir = safeResolve(root, batch.getSourceFolder());
                Path newDir = safeResolve(root, batch.getTargetFolder());
                Files.createDirectories(newDir);
                for (RenameHistoryItem it : items) {
                    Path src = oldDir.resolve(it.getOldFilename());
                    Path dst = newDir.resolve(it.getNewFilename());
                    Files.copy(src, backupDir.resolve(it.getOldFilename()), StandardCopyOption.REPLACE_EXISTING);
                    Files.move(src, dst);
                    verifyFile(dst);
                    it.setStepStatus("VERIFIED");
                    itemRepo.save(it);
                    completedSteps.add(it);
                }
                Files.deleteIfExists(oldDir);
            } else if ("IN_PLACE_RENAME".equals(batch.getOperationType()) || "SIMPLE_RENAME".equals(batch.getOperationType())) {
                Path dir = batch.getSourceFolder().isEmpty() ? root : safeResolve(root, batch.getSourceFolder());
                for (RenameHistoryItem it : items) {
                    Path src = dir.resolve(it.getOldFilename());
                    Path dst = dir.resolve(it.getNewFilename());
                    Files.copy(src, backupDir.resolve(it.getOldFilename()), StandardCopyOption.REPLACE_EXISTING);
                    if (!src.equals(dst)) {
                        if (Files.exists(dst)) throw new IOException("Collision at " + dst);
                        Files.move(src, dst);
                    }
                    verifyFile(dst);
                    it.setStepStatus("VERIFIED");
                    itemRepo.save(it);
                    completedSteps.add(it);
                }
            } else {
                Path targetDir = batch.getTargetFolder() == null || batch.getTargetFolder().isEmpty()
                        ? root
                        : safeResolve(root, batch.getTargetFolder());
                Files.createDirectories(targetDir);
                for (RenameHistoryItem it : items) {
                    Path staged = Path.of(it.getOldFolder()).resolve(it.getOldFilename());
                    Path dest = targetDir.resolve(it.getNewFilename());
                    if (Files.exists(dest)) {
                        throw new IOException("Collision at destination: " + dest.getFileName());
                    }
                    Files.copy(staged, backupDir.resolve(it.getOldFilename()), StandardCopyOption.REPLACE_EXISTING);
                    Files.copy(staged, dest);
                    verifyFile(dest);
                    it.setStepStatus("VERIFIED");
                    itemRepo.save(it);
                    completedSteps.add(it);
                }
            }

            batch.setStatus("EXECUTED");
            batchRepo.save(batch);
            return new BatchDto(batch, items);
        } catch (Exception e) {
            rollbackSteps(batch, completedSteps, root);
            batch.setStatus("FAILED_ROLLED_BACK");
            batchRepo.save(batch);
            throw new IllegalArgumentException("Execution failed and rolled back cleanly: " + e.getMessage());
        }
    }

    @Transactional
    public BatchDto undoBatch(Long batchId) {
        RenameBatch batch = batchRepo.findById(batchId)
                .orElseThrow(() -> new IllegalArgumentException("Batch not found: " + batchId));
        if (!"EXECUTED".equals(batch.getStatus()) && !"INTERRUPTED".equals(batch.getStatus())) {
            throw new IllegalArgumentException("Only EXECUTED or INTERRUPTED batches can be rolled back.");
        }
        List<RenameHistoryItem> items = itemRepo.findByBatchIdOrderByIdAsc(batchId);
        rollbackSteps(batch, items, getCatalogRoot());
        batch.setStatus("UNDONE");
        batch.setUndoneAt(Instant.now());
        batchRepo.save(batch);
        return new BatchDto(batch, items);
    }

    public List<BatchDto> getInterruptedBatches() {
        return batchRepo.findByStatus("INTERRUPTED").stream()
                .map(b -> new BatchDto(b, itemRepo.findByBatchIdOrderByIdAsc(b.getId())))
                .toList();
    }

    public List<BatchDto> getHistory() {
        return batchRepo.findAllByOrderByIdDesc().stream()
                .map(b -> new BatchDto(b, itemRepo.findByBatchIdOrderByIdAsc(b.getId())))
                .toList();
    }

    public byte[] exportBatchZip(Long batchId) {
        RenameBatch batch = batchRepo.findById(batchId)
                .orElseThrow(() -> new IllegalArgumentException("Batch not found: " + batchId));
        List<RenameHistoryItem> items = itemRepo.findByBatchIdOrderByIdAsc(batchId);
        Path root = getCatalogRoot();
        try (var baos = new java.io.ByteArrayOutputStream();
             var zos = new java.util.zip.ZipOutputStream(baos)) {
            for (RenameHistoryItem it : items) {
                Path targetDir = (it.getNewFolder() == null || it.getNewFolder().isEmpty())
                        ? root
                        : safeResolve(root, it.getNewFolder());
                Path file = targetDir.resolve(it.getNewFilename());
                if (Files.exists(file) && Files.isRegularFile(file)) {
                    zos.putNextEntry(new java.util.zip.ZipEntry(it.getNewFilename()));
                    Files.copy(file, zos);
                    zos.closeEntry();
                }
            }
            zos.finish();
            return baos.toByteArray();
        } catch (IOException e) {
            throw new IllegalArgumentException("Failed to export ZIP: " + e.getMessage());
        }
    }

    public List<NamingTemplate> listTemplates() { return templateRepo.findAllByOrderByIdDesc(); }

    @Transactional
    public NamingTemplate saveTemplate(NamingTemplate tpl) { return templateRepo.save(tpl); }

    @Transactional
    public void deleteTemplate(Long id) { templateRepo.deleteById(id); }

    private void rollbackSteps(RenameBatch batch, List<RenameHistoryItem> steps, Path root) {
        try {
            if ("FOLDER_RENAME".equals(batch.getOperationType())) {
                Path oldDir = safeResolve(root, batch.getSourceFolder());
                Path newDir = safeResolve(root, batch.getTargetFolder());
                Files.createDirectories(oldDir);
                for (RenameHistoryItem it : steps) {
                    Path cur = newDir.resolve(it.getNewFilename());
                    if (Files.exists(cur)) Files.move(cur, oldDir.resolve(it.getOldFilename()), StandardCopyOption.REPLACE_EXISTING);
                    it.setUndone(true);
                    it.setStepStatus("ROLLED_BACK");
                    itemRepo.save(it);
                }
                Files.deleteIfExists(newDir);
            } else if ("IN_PLACE_RENAME".equals(batch.getOperationType()) || "SIMPLE_RENAME".equals(batch.getOperationType())) {
                Path dir = batch.getSourceFolder().isEmpty() ? root : safeResolve(root, batch.getSourceFolder());
                for (RenameHistoryItem it : steps) {
                    Path cur = dir.resolve(it.getNewFilename());
                    Path orig = dir.resolve(it.getOldFilename());
                    if (Files.exists(cur) && !cur.equals(orig)) Files.move(cur, orig, StandardCopyOption.REPLACE_EXISTING);
                    it.setUndone(true);
                    it.setStepStatus("ROLLED_BACK");
                    itemRepo.save(it);
                }
            } else {
                Path targetDir = batch.getTargetFolder() == null || batch.getTargetFolder().isEmpty()
                        ? root
                        : safeResolve(root, batch.getTargetFolder());
                for (RenameHistoryItem it : steps) {
                    Files.deleteIfExists(targetDir.resolve(it.getNewFilename()));
                    it.setUndone(true);
                    it.setStepStatus("ROLLED_BACK");
                    itemRepo.save(it);
                }
            }
        } catch (IOException ignored) {
        }
    }

    private void verifyFile(Path dest) throws IOException {
        if (!Files.exists(dest) || !Files.isRegularFile(dest) || Files.size(dest) <= 0) {
            throw new IOException("Verification failed for target file: " + dest.getFileName());
        }
    }

    private List<Path> listSortedImages(Path dir) {
        try (Stream<Path> s = Files.list(dir)) {
            return s.filter(Files::isRegularFile)
                    .filter(p -> isAllowedImage(p.getFileName().toString()))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    private Path safeResolve(Path base, String rel) {
        Path normalizedBase = base.toAbsolutePath().normalize();
        Path resolved = normalizedBase.resolve(rel).normalize();
        if (!resolved.startsWith(normalizedBase)) {
            throw new SecurityException("Invalid path outside main folder: " + rel);
        }
        return resolved;
    }

    private boolean isAllowedImage(String name) {
        String ext = getExtension(name);
        return IMAGE_EXTS.contains(ext);
    }

    private String getExtension(String name) {
        int idx = name.lastIndexOf('.');
        return (idx >= 0 && idx < name.length() - 1) ? name.substring(idx + 1).toLowerCase(Locale.ROOT) : "";
    }

    private String stripExt(String name) {
        int idx = name.lastIndexOf('.');
        return idx > 0 ? name.substring(0, idx) : name;
    }

    private String sanitizeToken(String s) {
        return s == null ? "" : s.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
    }

    private String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public record ExplorerFile(String name, String relativePath, long sizeBytes, boolean isImage, String detectedBaseSku) {}
    public record ExplorerListing(String catalogRoot, String currentPath, List<String> subfolders, List<ExplorerFile> files) {}
    public record BatchDto(RenameBatch batch, List<RenameHistoryItem> items) {}
}
