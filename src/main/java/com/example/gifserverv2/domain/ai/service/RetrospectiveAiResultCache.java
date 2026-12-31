package com.example.gifserverv2.domain.ai.service;

import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

// AiUsageLimiter와 수명을 맞추려고 서버 메모리에 둔다. 재시작하면 비워지고, 서버를 여러 대로 늘리면 서버마다 따로 저장한다.
@Component
public class RetrospectiveAiResultCache {

    public static final int MAX_ENTRIES = 3_000;
    private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");

    public enum Action { POLISH, STRUCTURE, PORTFOLIO }

    private final Clock clock;
    private final int maxEntries;
    private final ConcurrentHashMap<Key, Entry> entries = new ConcurrentHashMap<>();

    private record Key(Long userId, Action action) {}

    private record Entry(LocalDate date, String inputHash, Object result) {}

    public RetrospectiveAiResultCache() {
        this(Clock.system(ZONE), MAX_ENTRIES);
    }

    RetrospectiveAiResultCache(Clock clock) {
        this(clock, MAX_ENTRIES);
    }

    RetrospectiveAiResultCache(Clock clock, int maxEntries) {
        this.clock = clock;
        this.maxEntries = maxEntries;
    }

    public <T> Optional<T> find(Long userId, Action action, String inputHash, Class<T> type) {
        Key key = new Key(userId, action);
        Entry entry = entries.get(key);
        if (entry == null) {
            return Optional.empty();
        }
        if (!entry.date().equals(LocalDate.now(clock))) {
            entries.remove(key, entry);
            return Optional.empty();
        }
        if (!entry.inputHash().equals(inputHash) || !type.isInstance(entry.result())) {
            return Optional.empty();
        }
        return Optional.of(type.cast(entry.result()));
    }

    public boolean put(Long userId, Action action, String inputHash, Object result) {
        LocalDate today = LocalDate.now(clock);
        Key key = new Key(userId, action);
        if (!entries.containsKey(key) && entries.size() >= maxEntries) {
            entries.values().removeIf(entry -> !entry.date().equals(today));
            if (entries.size() >= maxEntries) {
                return false;
            }
        }
        entries.put(key, new Entry(today, inputHash, result));
        return true;
    }

    int size() {
        return entries.size();
    }
}
