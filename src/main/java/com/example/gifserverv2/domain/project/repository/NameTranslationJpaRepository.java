package com.example.gifserverv2.domain.project.repository;

import com.example.gifserverv2.domain.project.entity.NameTranslationJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface NameTranslationJpaRepository extends JpaRepository<NameTranslationJpaEntity, Long> {

    List<NameTranslationJpaEntity> findAllBySourceHashIn(Collection<String> sourceHashes);
}
