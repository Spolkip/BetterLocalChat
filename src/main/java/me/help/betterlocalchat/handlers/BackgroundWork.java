package me.help.betterlocalchat.handlers;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;

final class BackgroundWork implements AutoCloseable {
    private final ThreadPoolExecutor executor;
    private final Logger logger;
    private final String name;
    private final AtomicBoolean reportedFull = new AtomicBoolean();

    BackgroundWork(String name, int capacity, Logger logger) {
        this.name = name;
        this.logger = logger;
        executor = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(capacity), task -> {
            Thread thread = new Thread(task, "BetterLocalChat-" + name);
            thread.setDaemon(true);
            return thread;
        });
    }

    void submit(Runnable task) {
        try {
            executor.execute(task);
            reportedFull.set(false);
        } catch (RejectedExecutionException error) {
            if (!executor.isShutdown() && reportedFull.compareAndSet(false, true)) {
                logger.warning("BetterLocalChat " + name + " queue is full. Some entries were skipped.");
            }
        }
    }

    @Override
    public void close() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(1, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException error) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
