package com.fixora.agent.diagnostics;

import com.fixora.agent.protocol.DiagnosticComponent;
import com.fixora.agent.protocol.StartScanCommand;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ParallelScanOrchestratorTest {

    @Test
    void executesRequestedComponentsConcurrently() throws Exception {
        CountDownLatch bothStarted = new CountDownLatch(2);
        CountDownLatch allowFinish = new CountDownLatch(1);
        BlockingQueue<String> threadNames = new LinkedBlockingQueue<>();

        try (ParallelScanOrchestrator orchestrator = new ParallelScanOrchestrator(Map.of(
                DiagnosticComponent.CPU, cmd -> {
                    threadNames.add(Thread.currentThread().getName());
                    bothStarted.countDown();
                    awaitLatch(bothStarted);
                    awaitLatch(allowFinish);
                },
                DiagnosticComponent.RAM, cmd -> {
                    threadNames.add(Thread.currentThread().getName());
                    bothStarted.countDown();
                    awaitLatch(bothStarted);
                    awaitLatch(allowFinish);
                }
        ))) {
            StartScanCommand command = new StartScanCommand(
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    Instant.now(),
                    List.of(DiagnosticComponent.CPU, DiagnosticComponent.RAM)
            );

            CompletableFuture<Void> scanFuture = orchestrator.executeScan(command);
            assertTrue(bothStarted.await(3, TimeUnit.SECONDS), "Both runners must start concurrently");
            allowFinish.countDown();
            scanFuture.get(3, TimeUnit.SECONDS);

            assertEquals(2, threadNames.size());
        }
    }

    @Test
    void deliversFastResultsProgressivelyBeforeSlowComponentsFinish() throws Exception {
        BlockingQueue<DiagnosticComponent> completedOrder = new LinkedBlockingQueue<>();
        CountDownLatch releaseSlow = new CountDownLatch(1);
        AtomicReference<UUID> observedScanId = new AtomicReference<>();

        try (ParallelScanOrchestrator orchestrator = new ParallelScanOrchestrator(Map.of(
                DiagnosticComponent.CPU, cmd -> {
                    observedScanId.set(cmd.scanId());
                    completedOrder.add(DiagnosticComponent.CPU);
                },
                DiagnosticComponent.STORAGE, cmd -> {
                    awaitLatch(releaseSlow);
                    completedOrder.add(DiagnosticComponent.STORAGE);
                }
        ))) {
            UUID scanId = UUID.randomUUID();
            StartScanCommand command = new StartScanCommand(
                    UUID.randomUUID(),
                    scanId,
                    Instant.now(),
                    List.of(DiagnosticComponent.STORAGE, DiagnosticComponent.CPU)
            );

            CompletableFuture<Void> scanFuture = orchestrator.executeScan(command);

            DiagnosticComponent firstFinished = completedOrder.poll(3, TimeUnit.SECONDS);
            assertEquals(DiagnosticComponent.CPU, firstFinished);
            assertFalse(scanFuture.isDone(), "Scan must not complete while STORAGE is still running");

            releaseSlow.countDown();
            scanFuture.get(3, TimeUnit.SECONDS);

            assertEquals(DiagnosticComponent.STORAGE, completedOrder.poll(1, TimeUnit.SECONDS));
            assertEquals(scanId, observedScanId.get());
        }
    }

    @Test
    void keepsComponentFailuresIndependent() throws Exception {
        BlockingQueue<DiagnosticComponent> completed = new LinkedBlockingQueue<>();

        try (ParallelScanOrchestrator orchestrator = new ParallelScanOrchestrator(Map.of(
                DiagnosticComponent.CPU, cmd -> {
                    throw new IllegalStateException("Simulated CPU runner failure");
                },
                DiagnosticComponent.RAM, cmd -> completed.add(DiagnosticComponent.RAM),
                DiagnosticComponent.GPU, cmd -> completed.add(DiagnosticComponent.GPU)
        ))) {
            StartScanCommand command = new StartScanCommand(
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    Instant.now(),
                    List.of(DiagnosticComponent.CPU, DiagnosticComponent.RAM, DiagnosticComponent.GPU)
            );

            orchestrator.executeScan(command).get(3, TimeUnit.SECONDS);

            assertTrue(completed.contains(DiagnosticComponent.RAM));
            assertTrue(completed.contains(DiagnosticComponent.GPU));
            assertEquals(2, completed.size());
        }
    }

    @Test
    void shutsDownSafelyAndRejectsSubsequentScans() throws Exception {
        CountDownLatch taskStarted = new CountDownLatch(1);
        CountDownLatch taskInterrupted = new CountDownLatch(1);

        ParallelScanOrchestrator orchestrator = new ParallelScanOrchestrator(Map.of(
                DiagnosticComponent.WINDOWS_HEALTH, cmd -> {
                    taskStarted.countDown();
                    try {
                        Thread.sleep(10_000);
                    } catch (InterruptedException ex) {
                        taskInterrupted.countDown();
                        Thread.currentThread().interrupt();
                    }
                }
        ));

        StartScanCommand command = new StartScanCommand(
                UUID.randomUUID(),
                UUID.randomUUID(),
                Instant.now(),
                List.of(DiagnosticComponent.WINDOWS_HEALTH)
        );

        orchestrator.executeScan(command);
        assertTrue(taskStarted.await(3, TimeUnit.SECONDS));

        orchestrator.close();

        assertTrue(orchestrator.isClosed());
        assertTrue(taskInterrupted.await(3, TimeUnit.SECONDS), "Running task should be interrupted on close");

        CompletableFuture<Void> postClose = orchestrator.executeScan(command);
        ExecutionException ex = assertThrows(ExecutionException.class, () -> postClose.get(1, TimeUnit.SECONDS));
        assertInstanceOf(IllegalStateException.class, ex.getCause());
    }

    private static void awaitLatch(CountDownLatch latch) {
        try {
            if (!latch.await(3, TimeUnit.SECONDS)) {
                throw new AssertionError("Timed out waiting on latch");
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new AssertionError("Interrupted while waiting on latch", ex);
        }
    }
}
