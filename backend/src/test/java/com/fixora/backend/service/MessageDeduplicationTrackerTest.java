package com.fixora.backend.service;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MessageDeduplicationTrackerTest {

    @Test
    void rejectsDuplicateMessageIdsAndAllowsNewOnes() {
        MessageDeduplicationTracker tracker = new MessageDeduplicationTracker();
        UUID id1 = UUID.randomUUID();
        UUID id2 = UUID.randomUUID();

        assertTrue(tracker.markIfNew(id1));
        assertFalse(tracker.markIfNew(id1));
        assertTrue(tracker.markIfNew(id2));
    }

    @Test
    void evictsOldestWhenBoundedCapacityReachedAndSupportsReset() {
        MessageDeduplicationTracker tracker = new MessageDeduplicationTracker(2);
        UUID id1 = UUID.randomUUID();
        UUID id2 = UUID.randomUUID();
        UUID id3 = UUID.randomUUID();

        assertTrue(tracker.markIfNew(id1));
        assertTrue(tracker.markIfNew(id2));
        assertTrue(tracker.markIfNew(id3));

        // id1 was evicted as oldest
        assertTrue(tracker.markIfNew(id1));

        tracker.reset();
        assertTrue(tracker.markIfNew(id3));
    }

    @Test
    void rejectsNullMessageIdAndInvalidCapacity() {
        MessageDeduplicationTracker tracker = new MessageDeduplicationTracker();
        assertThrows(NullPointerException.class, () -> tracker.markIfNew(null));
        assertThrows(IllegalArgumentException.class, () -> new MessageDeduplicationTracker(0));
    }
}
