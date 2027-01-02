package com.fixora.agent.diagnostics;

import com.fixora.agent.client.AgentCommandHandler;
import com.fixora.agent.protocol.DiagnosticComponent;
import com.fixora.agent.protocol.StartScanCommand;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Dispatches requested diagnostic component runners concurrently using a bounded worker pool
 * so each component reports progress and results immediately upon completion.
 */
public final class ParallelScanOrchestrator implements AgentCommandHandler, AutoCloseable {

    public static final int DEFAULT_MAX_WORKERS = 6;
    private static final long SHUTDOWN_TIMEOUT_SECONDS = 5L;

    private final Map<DiagnosticComponent, Consumer<StartScanCommand>> runners;
    private final ExecutorService executor;
    private final AtomicBoolean closed = new AtomicBoolean(false);

    public ParallelScanOrchestrator(Map<DiagnosticComponent, Consumer<StartScanCommand>> runners) {
        this(runners, DEFAULT_MAX_WORKERS);
    }

    public ParallelScanOrchestrator(Map<DiagnosticComponent, Consumer<StartScanCommand>> runners, int maxWorkers) {
        Objects.requireNonNull(runners, "runners must not be null");
        if (maxWorkers <= 0) {
            throw new IllegalArgumentException("maxWorkers must be positive");
        }
        EnumMap<DiagnosticComponent, Consumer<StartScanCommand>> copy = new EnumMap<>(DiagnosticComponent.class);
        for (Map.Entry<DiagnosticComponent, Consumer<StartScanCommand>> entry : runners.entrySet()) {
            DiagnosticComponent component = Objects.requireNonNull(entry.getKey(), "component key must not be null");
            Consumer<StartScanCommand> runner = Objects.requireNonNull(entry.getValue(), "runner must not be null");
            copy.put(component, runner);
        }
        this.runners = Map.copyOf(copy);
        this.executor = Executors.newFixedThreadPool(maxWorkers, new ScanWorkerThreadFactory());
    }

    @Override
    public void onStartScan(StartScanCommand command) {
        executeScan(command);
    }

    /**
     * Submits each requested diagnostic component concurrently and returns a future that completes
     * only when every submitted component runner has finished.
     */
    public CompletableFuture<Void> executeScan(StartScanCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        if (closed.get() || executor.isShutdown()) {
            return CompletableFuture.failedFuture(new IllegalStateException("ParallelScanOrchestrator is closed"));
        }

        Set<DiagnosticComponent> requestedComponents = new LinkedHashSet<>(command.components());
        List<CompletableFuture<Void>> componentFutures = new ArrayList<>(requestedComponents.size());

        for (DiagnosticComponent component : requestedComponents) {
            Consumer<StartScanCommand> runner = runners.get(component);
            if (runner == null) {
                continue;
            }
            try {
                CompletableFuture<Void> future = CompletableFuture.runAsync(() -> {
                    try {
                        runner.accept(command);
                    } catch (Throwable ignored) {
                        // Component failures must remain independent so sibling diagnostics continue.
                    }
                }, executor);
                componentFutures.add(future);
            } catch (RejectedExecutionException ex) {
                componentFutures.add(CompletableFuture.failedFuture(ex));
            }
        }

        if (componentFutures.isEmpty()) {
            return CompletableFuture.completedFuture(null);
        }
        return CompletableFuture.allOf(componentFutures.toArray(CompletableFuture[]::new));
    }

    public boolean isClosed() {
        return closed.get();
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        executor.shutdownNow();
        try {
            executor.awaitTermination(SHUTDOWN_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private static final class ScanWorkerThreadFactory implements ThreadFactory {
        private final AtomicInteger threadNumber = new AtomicInteger(1);

        @Override
        public Thread newThread(Runnable runnable) {
            Thread thread = new Thread(runnable, "fixora-scan-worker-" + threadNumber.getAndIncrement());
            thread.setDaemon(true);
            return thread;
        }
    }
}
