package com.clipcraft.service;

import javafx.concurrent.Task;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Central managed concurrency coordinator for ClipCraft Studio.
 * Replaces ad-hoc raw Threads with bounded named ExecutorServices,
 * mutual exclusion for heavy FFmpeg jobs, cancelable task handles,
 * and deterministic shutdown cleanup so no FFmpeg process is orphaned.
 */
public class StudioTaskManager {

    private final ExecutorService exportExecutor;
    private final ExecutorService previewExecutor;
    private final ExecutorService editExecutor;
    private final ExecutorService importExecutor;

    private volatile ActiveJob activeExport;
    private volatile ActiveJob activePreview;
    private volatile ActiveJob activeEdit;

    public StudioTaskManager() {
        this.exportExecutor = Executors.newSingleThreadExecutor(namedDaemonFactory("ClipCraft-Export"));
        this.previewExecutor = Executors.newSingleThreadExecutor(namedDaemonFactory("ClipCraft-Preview"));
        this.editExecutor = Executors.newSingleThreadExecutor(namedDaemonFactory("ClipCraft-EditTool"));
        int importThreads = Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors()));
        this.importExecutor = Executors.newFixedThreadPool(importThreads, namedDaemonFactory("ClipCraft-Import"));
    }

    private ThreadFactory namedDaemonFactory(String prefix) {
        AtomicInteger counter = new AtomicInteger(1);
        return runnable -> {
            Thread t = new Thread(runnable, prefix + "-" + counter.getAndIncrement());
            t.setDaemon(true);
            return t;
        };
    }

    public ExecutorService getImportExecutor() {
        return importExecutor;
    }

    public synchronized boolean isExportRunning() {
        return activeExport != null && !activeExport.isDone();
    }

    public synchronized boolean isEditRunning() {
        return activeEdit != null && !activeEdit.isDone();
    }

    public synchronized boolean isPreviewRunning() {
        return activePreview != null && !activePreview.isDone();
    }

    public synchronized boolean submitExport(Task<?> task, AtomicBoolean cancelFlag) {
        if (isExportRunning()) {
            return false;
        }
        Future<?> future = exportExecutor.submit(task);
        activeExport = new ActiveJob(task, future, cancelFlag);
        return true;
    }

    public synchronized void submitPreview(Task<?> task, AtomicBoolean cancelFlag) {
        // Auto-cancel any previous preview render so two previews never race on the same temp file
        cancelPreview();
        Future<?> future = previewExecutor.submit(task);
        activePreview = new ActiveJob(task, future, cancelFlag);
    }

    public synchronized boolean submitEdit(Task<?> task, AtomicBoolean cancelFlag) {
        if (isEditRunning()) {
            return false;
        }
        Future<?> future = editExecutor.submit(task);
        activeEdit = new ActiveJob(task, future, cancelFlag);
        return true;
    }

    public void submitImportCoordinator(Task<?> task) {
        Thread t = new Thread(task, "ClipCraft-Import-Coordinator");
        t.setDaemon(true);
        t.start();
    }

    public synchronized void cancelExport() {
        if (activeExport != null) {
            activeExport.cancel();
            activeExport = null;
        }
    }

    public synchronized void cancelPreview() {
        if (activePreview != null) {
            activePreview.cancel();
            activePreview = null;
        }
    }

    public synchronized void cancelEdit() {
        if (activeEdit != null) {
            activeEdit.cancel();
            activeEdit = null;
        }
    }

    public synchronized void shutdown() {
        cancelExport();
        cancelPreview();
        cancelEdit();
        exportExecutor.shutdownNow();
        previewExecutor.shutdownNow();
        editExecutor.shutdownNow();
        importExecutor.shutdownNow();
    }

    private static final class ActiveJob {
        private final Task<?> task;
        private final Future<?> future;
        private final AtomicBoolean cancelFlag;

        private ActiveJob(Task<?> task, Future<?> future, AtomicBoolean cancelFlag) {
            this.task = task;
            this.future = future;
            this.cancelFlag = cancelFlag;
        }

        private boolean isDone() {
            return future == null || future.isDone();
        }

        private void cancel() {
            if (cancelFlag != null) {
                cancelFlag.set(true);
            }
            if (task != null) {
                task.cancel(true);
            }
            if (future != null) {
                future.cancel(true);
            }
        }
    }
}
