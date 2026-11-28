package dev.voxelbotrix.cfm.logging;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TraceIdsTest {
    @Test
    void traceIdsArePrefixedAndUniqueAcrossOperations() {
        String first = TraceIds.newTraceId();
        String second = TraceIds.newTraceId();

        assertTrue(first.matches("cfm-[0-9a-f-]{12}"));
        assertNotEquals(first, second);
    }
}
