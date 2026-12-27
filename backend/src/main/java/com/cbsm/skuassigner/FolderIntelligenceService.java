package com.cbsm.skuassigner;

import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

@Service
public class FolderIntelligenceService {

    private static final Pattern SKU_BASE_PATTERN = Pattern.compile("^([A-Z]{2,6})(\\d+)(?:_[A-Z0-9]+)*$");

    public DetectionReport analyzeCatalog(Path catalogRoot, String selectedCategory) {
        Set<String> categories = new TreeSet<>();
        List<String> productFolders = new ArrayList<>();
        Map<String, List<String>> skuLocations = new HashMap<>();
        Map<String, Integer> maxNumByPrefix = new HashMap<>();
        Set<String> conventions = new TreeSet<>();

        try (Stream<Path> walk = Files.walk(catalogRoot, 3)) {
            for (Path p : walk.toList()) {
                if (p.equals(catalogRoot)) continue;
                Path rel = catalogRoot.relativize(p);
                int depth = rel.getNameCount();
                if (Files.isDirectory(p)) {
                    if (depth == 1) {
                        categories.add(rel.getName(0).toString());
                    } else if (depth == 2) {
                        productFolders.add(rel.toString().replace('\\', '/'));
                    }
                } else if (Files.isRegularFile(p)) {
                    String fn = p.getFileName().toString();
                    String base = stripExt(fn).toUpperCase(Locale.ROOT);
                    Matcher m = SKU_BASE_PATTERN.matcher(base);
                    if (m.matches()) {
                        String prefix = m.group(1);
                        int num = Integer.parseInt(m.group(2));
                        String prodId = prefix + num;
                        maxNumByPrefix.merge(prefix, num, Math::max);
                        skuLocations.computeIfAbsent(base, k -> new ArrayList<>())
                                .add(rel.toString().replace('\\', '/'));
                        String[] parts = base.split("_");
                        boolean hasColour = Arrays.stream(parts).skip(1).anyMatch(tok -> !tok.matches("V\\d+|OG"));
                        conventions.add(hasColour
                                ? "MULTI_COLOUR (" + prefix + "###_V#_COLOUR)"
                                : "SINGLE_COLOUR (" + prefix + "#_V#)");
                    }
                }
            }
        } catch (IOException ignored) {
        }

        List<String> duplicateIdentifiers = skuLocations.entrySet().stream()
                .filter(e -> e.getValue().size() > 1)
                .map(e -> e.getKey() + " (" + String.join(", ", e.getValue()) + ")")
                .toList();

        String activeCat = (selectedCategory != null && !selectedCategory.isBlank())
                ? selectedCategory.trim().toUpperCase(Locale.ROOT)
                : (categories.isEmpty() ? "MS" : categories.iterator().next());
        int nextNum = maxNumByPrefix.getOrDefault(activeCat, 100) + 1;
        String suggestedNextId = activeCat + nextNum;

        return new DetectionReport(
                catalogRoot.toString(),
                new ArrayList<>(categories),
                productFolders,
                new ArrayList<>(conventions),
                suggestedNextId,
                duplicateIdentifiers
        );
    }

    public String extractBaseSku(String filename) {
        String base = stripExt(filename).toUpperCase(Locale.ROOT);
        Matcher m = SKU_BASE_PATTERN.matcher(base);
        return m.matches() ? m.group(1) + m.group(2) : null;
    }

    private String stripExt(String name) {
        int i = name.lastIndexOf('.');
        return i > 0 ? name.substring(0, i) : name;
    }

    public record DetectionReport(
            String catalogRoot,
            List<String> mainCategories,
            List<String> productFolders,
            List<String> detectedConventions,
            String suggestedNextProductId,
            List<String> duplicateIdentifiers
    ) {}
}
