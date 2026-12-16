package com.example.gifserverv2.domain.ai.service;

import com.example.gifserverv2.domain.ai.service.AiTranslationService.NameToTransliterate;
import com.example.gifserverv2.domain.project.entity.NameTranslationJpaEntity;
import com.example.gifserverv2.domain.project.event.ProjectNameTranslationRequestedEvent;
import com.example.gifserverv2.domain.project.event.ProjectNameTranslationRequestedEvent.Name;
import com.example.gifserverv2.domain.project.repository.NameTranslationJpaRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

// 프로젝트명·팀명·팀원 이름의 일본어 표기를 만들어 캐시에 저장한다. 요청한 쪽의 응답이 늦어지지 않도록 비동기로 처리한다.
// 진행 중·실패 기록은 서버 메모리에 두므로 서버를 여러 대로 늘리면 서버마다 따로 관리된다. (저장 경쟁은 unique 제약이 막는다)
@Slf4j
@Service
public class ProjectNameTranslationService {

    // 같은 이름의 표기가 실패하면 이 시간 동안은 다시 시도하지 않는다. (장애·키 오류 시 조회마다 OpenAI 를 부르지 않게)
    static final Duration RETRY_AFTER_FAILURE = Duration.ofMinutes(10);

    private final NameTranslationJpaRepository nameTranslationRepository;
    private final AiTranslationService translationService;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    // 키는 sourceHash. 다른 프로젝트에 같은 이름이 있어도 동시에 한 번만 요청한다.
    private final Set<String> inProgress = ConcurrentHashMap.newKeySet();
    private final ConcurrentHashMap<String, Instant> failures = new ConcurrentHashMap<>();

    @Autowired
    public ProjectNameTranslationService(NameTranslationJpaRepository nameTranslationRepository,
                                         AiTranslationService translationService,
                                         PlatformTransactionManager transactionManager) {
        this(nameTranslationRepository, translationService, transactionManager, Clock.systemUTC());
    }

    ProjectNameTranslationService(NameTranslationJpaRepository nameTranslationRepository,
                                  AiTranslationService translationService,
                                  PlatformTransactionManager transactionManager,
                                  Clock clock) {
        this.nameTranslationRepository = nameTranslationRepository;
        this.translationService = translationService;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    @Async
    @TransactionalEventListener(fallbackExecution = true)
    public void onNameTranslationRequested(ProjectNameTranslationRequestedEvent event) {
        try {
            translateNames(event.projectId(), event.names());
        } catch (Exception e) {
            log.warn("[Translation] Error while processing Japanese name notation for project {}: {}", event.projectId(), e.getMessage());
        }
    }

    void translateNames(Long projectId, List<Name> names) {
        if (!translationService.isAvailable()) {
            return;
        }

        Map<String, Name> requested = new LinkedHashMap<>();
        for (Name name : names) {
            if (name.kind() != null && NameTranslationJpaEntity.isTranslatable(name.source())) {
                requested.putIfAbsent(NameTranslationJpaEntity.sourceHash(name.kind(), name.source()), name);
            }
        }
        List<String> claimed = requested.keySet().stream().filter(inProgress::add).toList();
        if (claimed.isEmpty()) {
            return;
        }

        try {
            Map<String, Name> targets = new LinkedHashMap<>();
            for (String hash : claimed) {
                if (!recentlyFailed(hash)) {
                    targets.put(hash, requested.get(hash));
                }
            }
            if (targets.isEmpty()) {
                return;
            }
            Set<String> saved = transactionTemplate.execute(status -> alreadySaved(targets));
            targets.keySet().removeAll(saved);
            if (targets.isEmpty()) {
                return;
            }

            List<String> hashes = new ArrayList<>(targets.keySet());
            List<NameToTransliterate> inputs = new ArrayList<>();
            for (int i = 0; i < hashes.size(); i++) {
                Name name = targets.get(hashes.get(i));
                inputs.add(new NameToTransliterate(String.valueOf(i), name.kind(), name.source()));
            }

            Map<String, String> translated;
            try {
                translated = translationService.transliterateNamesToJapanese(inputs);
            } catch (Exception e) {
                markFailed(hashes);
                log.warn("[Translation] Failed to create Japanese name notation for project {}: {}", projectId, e.getMessage());
                return;
            }

            Instant now = clock.instant();
            List<NameTranslationJpaEntity> toSave = new ArrayList<>();
            List<String> rejected = new ArrayList<>();
            for (int i = 0; i < hashes.size(); i++) {
                Name name = targets.get(hashes.get(i));
                String ja = translated.get(String.valueOf(i));
                if (ja == null) {
                    rejected.add(hashes.get(i));
                } else {
                    toSave.add(new NameTranslationJpaEntity(name.kind(), name.source(), ja, now));
                }
            }
            if (!rejected.isEmpty()) {
                markFailed(rejected);
                log.warn("[Translation] Project {}: skipping {} Japanese name notations that were missing or failed validation.",
                        projectId, rejected.size());
            }
            save(projectId, toSave);
        } finally {
            claimed.forEach(inProgress::remove);
        }
    }

    private Set<String> alreadySaved(Map<String, Name> targets) {
        return nameTranslationRepository.findAllBySourceHashIn(targets.keySet()).stream()
                .filter(saved -> {
                    Name name = targets.get(saved.getSourceHash());
                    return name != null && saved.matches(name.kind(), name.source());
                })
                .map(NameTranslationJpaEntity::getSourceHash)
                .collect(Collectors.toSet());
    }

    // 다른 서버가 같은 이름을 먼저 저장하면 unique 제약에 걸려 이 배치는 롤백된다. 저장된 값은 다음 조회부터 쓰이고,
    // 롤백된 나머지는 다음 일본어 조회 때 다시 요청된다.
    private void save(Long projectId, List<NameTranslationJpaEntity> toSave) {
        if (toSave.isEmpty()) {
            return;
        }
        try {
            transactionTemplate.executeWithoutResult(status -> nameTranslationRepository.saveAll(toSave));
        } catch (DataIntegrityViolationException e) {
            log.warn("[Translation] Failed to save Japanese name notation for project {} (name already saved): {}", projectId, e.getMessage());
            return;
        } catch (RuntimeException e) {
            markFailed(toSave.stream().map(NameTranslationJpaEntity::getSourceHash).toList());
            log.warn("[Translation] Failed to save Japanese name notation for project {}: {}", projectId, e.getMessage());
            return;
        }
        toSave.forEach(saved -> failures.remove(saved.getSourceHash()));
    }

    private void markFailed(List<String> hashes) {
        Instant now = clock.instant();
        hashes.forEach(hash -> failures.put(hash, now));
    }

    private boolean recentlyFailed(String hash) {
        Instant failedAt = failures.get(hash);
        if (failedAt == null) {
            return false;
        }
        if (failedAt.plus(RETRY_AFTER_FAILURE).isAfter(clock.instant())) {
            return true;
        }
        failures.remove(hash, failedAt);
        return false;
    }
}
