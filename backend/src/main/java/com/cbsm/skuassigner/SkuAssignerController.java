package com.cbsm.skuassigner;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/sku-studio")
@CrossOrigin(origins = "*")
public class SkuAssignerController {

    private final SkuAssignerService service;
    private final ImageProcessingService imageService;

    public SkuAssignerController(SkuAssignerService service, ImageProcessingService imageService) {
        this.service = service;
        this.imageService = imageService;
    }

    @ExceptionHandler({IllegalArgumentException.class, SecurityException.class})
    public ResponseEntity<Map<String, Object>> handleBadArg(RuntimeException ex) {
        return ResponseEntity.badRequest().body(Map.of("success", false, "message", ex.getMessage()));
    }

    @GetMapping("/folders/detect")
    public Map<String, Object> detect(@RequestParam(required = false) String category) {
        return Map.of("success", true, "data", service.detectCatalog(category));
    }

    @PutMapping("/catalog-root")
    public Map<String, Object> updateRoot(@RequestBody Map<String, String> body) {
        service.updateCatalogRoot(body.getOrDefault("catalogRoot", ""));
        return Map.of("success", true, "data", service.detectCatalog(null));
    }

    @GetMapping("/explorer")
    public Map<String, Object> explore(
            @RequestParam(required = false, defaultValue = "") String path,
            @RequestParam(required = false, defaultValue = "") String q) {
        return Map.of("success", true, "data", service.exploreFolder(path, q));
    }

    @GetMapping("/explorer/image")
    public ResponseEntity<Resource> explorerImage(@RequestParam String path) {
        Path file = service.resolveSafeFile(path);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(new FileSystemResource(file));
    }

    @PostMapping("/preview/quick-assign")
    public Map<String, Object> previewQuickAssign(
            @RequestParam("files") MultipartFile[] files,
            @RequestParam(required = false, defaultValue = "") String mainCategory,
            @RequestParam(required = false, defaultValue = "") String folderNumber,
            @RequestParam String productId,
            @RequestParam(required = false) String colourCode,
            @RequestParam(defaultValue = "1") int startView,
            @RequestParam(defaultValue = "false") boolean includeOg,
            @RequestParam(required = false) String performedBy) {
        return Map.of("success", true, "data",
                service.previewImages("QUICK_ASSIGN", files, mainCategory, folderNumber, productId, colourCode, startView, includeOg, performedBy));
    }

    @PostMapping("/preview/bulk-rename")
    public Map<String, Object> previewBulkRename(
            @RequestParam("files") MultipartFile[] files,
            @RequestParam(required = false, defaultValue = "") String mainCategory,
            @RequestParam(required = false, defaultValue = "") String folderNumber,
            @RequestParam String customPrefix,
            @RequestParam(required = false) String colourCode,
            @RequestParam(defaultValue = "1") int startView,
            @RequestParam(defaultValue = "false") boolean includeOg,
            @RequestParam(required = false) String performedBy) {
        return Map.of("success", true, "data",
                service.previewImages("BULK_RENAME", files, mainCategory, folderNumber, customPrefix, colourCode, startView, includeOg, performedBy));
    }

    @PostMapping("/preview/in-place-rename")
    public Map<String, Object> previewInPlace(@RequestBody Map<String, Object> body) {
        return Map.of("success", true, "data",
                service.previewInPlaceFolderRename(
                        String.valueOf(body.getOrDefault("sourceFolder", "")),
                        String.valueOf(body.getOrDefault("productId", "")),
                        body.get("colourCode") != null ? String.valueOf(body.get("colourCode")) : null,
                        Integer.parseInt(String.valueOf(body.getOrDefault("startView", "1"))),
                        Boolean.parseBoolean(String.valueOf(body.getOrDefault("includeOg", "false"))),
                        body.get("performedBy") != null ? String.valueOf(body.get("performedBy")) : null));
    }

    @PostMapping("/preview/simple-rename")
    public Map<String, Object> previewSimpleRename(@RequestBody Map<String, Object> body) {
        return Map.of("success", true, "data",
                service.previewSimpleRename(
                        String.valueOf(body.getOrDefault("sourceFolder", "")),
                        String.valueOf(body.getOrDefault("prefix", "")),
                        String.valueOf(body.getOrDefault("suffix", "")),
                        String.valueOf(body.getOrDefault("findText", "")),
                        String.valueOf(body.getOrDefault("replaceText", "")),
                        Boolean.parseBoolean(String.valueOf(body.getOrDefault("addSequence", "false"))),
                        body.get("performedBy") != null ? String.valueOf(body.get("performedBy")) : null));
    }

    @PostMapping("/preview/folder-rename")
    public Map<String, Object> previewFolderRename(@RequestBody Map<String, String> body) {
        return Map.of("success", true, "data",
                service.previewFolderRename(
                        body.getOrDefault("oldFolder", ""),
                        body.getOrDefault("newFolderName", ""),
                        body.get("performedBy")));
    }

    @PutMapping("/preview/{batchId}/items/{itemId}")
    public Map<String, Object> overrideItem(
            @PathVariable Long batchId,
            @PathVariable Long itemId,
            @RequestBody Map<String, String> body) {
        return Map.of("success", true, "data",
                service.overridePreviewItem(batchId, itemId, body.getOrDefault("newFilename", "")));
    }

    @PostMapping("/execute/{batchId}")
    public Map<String, Object> execute(@PathVariable Long batchId) {
        return Map.of("success", true, "data", service.executeBatch(batchId));
    }

    @PostMapping("/undo/{batchId}")
    public Map<String, Object> undo(@PathVariable Long batchId) {
        return Map.of("success", true, "data", service.undoBatch(batchId));
    }

    @GetMapping("/recovery/interrupted")
    public Map<String, Object> interrupted() {
        return Map.of("success", true, "data", service.getInterruptedBatches());
    }

    @PostMapping("/images/process")
    @SuppressWarnings("unchecked")
    public Map<String, Object> processImages(@RequestBody Map<String, Object> body) {
        List<String> paths = (List<String>) body.getOrDefault("paths", List.of());
        String fmt = String.valueOf(body.getOrDefault("targetFormat", "jpg"));
        float q = Float.parseFloat(String.valueOf(body.getOrDefault("quality", "0.85")));
        int maxW = Integer.parseInt(String.valueOf(body.getOrDefault("maxWidth", "1600")));
        return Map.of("success", true, "data",
                imageService.convertAndCompress(service.getCatalogRoot(), paths, fmt, q, maxW));
    }

    @PostMapping("/images/stamp-sku")
    @SuppressWarnings("unchecked")
    public Map<String, Object> stampSku(@RequestBody Map<String, Object> body) {
        List<String> paths = (List<String>) body.getOrDefault("paths", List.of());
        String position = String.valueOf(body.getOrDefault("position", "BOTTOM_RIGHT"));
        boolean baseOnly = Boolean.parseBoolean(String.valueOf(body.getOrDefault("baseSkuOnly", "false")));
        return Map.of("success", true, "data",
                imageService.stampSkuOnImages(service.getCatalogRoot(), paths, position, baseOnly));
    }

    @GetMapping("/templates")
    public Map<String, Object> listTemplates() {
        return Map.of("success", true, "data", service.listTemplates());
    }

    @PostMapping("/templates")
    public Map<String, Object> saveTemplate(@RequestBody NamingTemplate tpl) {
        return Map.of("success", true, "data", service.saveTemplate(tpl));
    }

    @DeleteMapping("/templates/{id}")
    public Map<String, Object> deleteTemplate(@PathVariable Long id) {
        service.deleteTemplate(id);
        return Map.of("success", true, "data", true);
    }

    @GetMapping("/history")
    public Map<String, Object> history() {
        return Map.of("success", true, "data", service.getHistory());
    }

    @GetMapping("/batches/{batchId}/download")
    public ResponseEntity<byte[]> downloadZip(@PathVariable Long batchId) {
        byte[] zip = service.exportBatchZip(batchId);
        return ResponseEntity.ok()
                .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=sku_batch_" + batchId + ".zip")
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(zip);
    }
}
