package com.lumintra.backend.iam.infrastructure.bootstrap;

import com.lumintra.backend.iam.infrastructure.persistence.entity.DesignCriterionEntity;
import com.lumintra.backend.iam.infrastructure.persistence.repository.DesignCriterionRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** Gives an empty system a starting list of criteria. Removed criteria still count, so edits are never undone. */
@Component
@Order(1)
@RequiredArgsConstructor
public class DesignCriterionSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DesignCriterionSeeder.class);
    static final List<String> DEFAULT_NAMES = List.of(
            "Anime", "Chibi", "Cyberpunk", "Hoạt ảnh nhiều khung", "Logo và chữ", "Động vật", "Xe và tốc độ");

    private final DesignCriterionRepository criteria;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (criteria.count() > 0) {
            return;
        }
        criteria.saveAll(DEFAULT_NAMES.stream().map(DesignCriterionEntity::create).toList());
        log.info("Seeded default design criteria [count={}]", DEFAULT_NAMES.size());
    }
}
