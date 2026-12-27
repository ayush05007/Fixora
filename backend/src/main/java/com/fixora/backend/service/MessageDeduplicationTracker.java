package com.fixora.backend.service;

import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Thread-safe bounded tracker for recently processed protocol message IDs
 * to prevent duplicate message processing.
 */
@Service
public class MessageDeduplicationTracker {

    public static final int DEFAULT_MAX_ENTRIES = 1024;

    private final int maxEntries;
    private final Map<UUID, Boolean> seenIds;

    public MessageDeduplicationTracker() {
        this(DEFAULT_MAX_ENTRIES);
    }

    public MessageDeduplicationTracker(int maxEntries) {
        if (maxEntries < 1) {
            throw new IllegalArgumentException("maxEntries must be at least 1");
        }
        this.maxEntries = maxEntries;
        this.seenIds = new LinkedHashMap<>(16, 0.75f, false) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<UUID, Boolean> eldest) {
                return size() > MessageDeduplicationTracker.this.maxEntries;
            }
        };
    }

    public synchronized boolean markIfNew(UUID messageId) {
        Objects.requireNonNull(messageId, "messageId must not be null");
        if (seenIds.containsKey(messageId)) {
            return false;
        }
        seenIds.put(messageId, Boolean.TRUE);
        return true;
    }

    public synchronized void reset() {
        seenIds.clear();
    }
}
