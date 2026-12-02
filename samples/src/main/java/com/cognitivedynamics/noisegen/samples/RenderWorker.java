package com.cognitivedynamics.noisegen.samples;

import javafx.concurrent.Task;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** Runs one render at a time and presents only the latest request on the FX thread. */
public final class RenderWorker implements AutoCloseable {
    private final ExecutorService executor = Executors.newSingleThreadExecutor(
        Thread.ofPlatform().daemon().name("sample-render").factory());
    private Task<?> current;

    public boolean busy() {
        return current != null;
    }

    public <T> void submit(Callable<T> render, Consumer<T> display, Consumer<Throwable> failure) {
        if (current != null) current.cancel(true);
        Task<T> task = new Task<>() {
            @Override
            protected T call() throws Exception {
                return render.call();
            }
        };
        current = task;
        task.setOnSucceeded(event -> {
            if (current != task) return;
            current = null;
            try {
                display.accept(task.getValue());
            } catch (RuntimeException e) {
                failure.accept(e);
            }
        });
        task.setOnFailed(event -> {
            if (current != task) return;
            current = null;
            failure.accept(task.getException());
        });
        executor.execute(task);
    }

    @Override
    public void close() {
        if (current != null) current.cancel(true);
        current = null;
        executor.shutdownNow();
    }
}
