package com.cbsm.skuassigner;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "naming_templates")
public class NamingTemplate {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 120)
    private String templateName;

    @Column(nullable = false, length = 30)
    private String mainCategory;

    @Column(nullable = false, length = 30)
    private String patternType = "MULTI_COLOUR";

    @Column(length = 20)
    private String defaultColourCode;

    @Column(nullable = false)
    private boolean includeOg = true;

    @Column(nullable = false)
    private int startView = 1;

    private Instant createdAt = Instant.now();

    public Long getId() { return id; }
    public String getTemplateName() { return templateName; }
    public void setTemplateName(String templateName) { this.templateName = templateName; }
    public String getMainCategory() { return mainCategory; }
    public void setMainCategory(String mainCategory) { this.mainCategory = mainCategory; }
    public String getPatternType() { return patternType; }
    public void setPatternType(String patternType) { this.patternType = patternType; }
    public String getDefaultColourCode() { return defaultColourCode; }
    public void setDefaultColourCode(String defaultColourCode) { this.defaultColourCode = defaultColourCode; }
    public boolean isIncludeOg() { return includeOg; }
    public void setIncludeOg(boolean includeOg) { this.includeOg = includeOg; }
    public int getStartView() { return startView; }
    public void setStartView(int startView) { this.startView = startView; }
    public Instant getCreatedAt() { return createdAt; }
}
