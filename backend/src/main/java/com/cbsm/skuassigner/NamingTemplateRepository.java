package com.cbsm.skuassigner;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface NamingTemplateRepository extends JpaRepository<NamingTemplate, Long> {
    List<NamingTemplate> findAllByOrderByIdDesc();
}
