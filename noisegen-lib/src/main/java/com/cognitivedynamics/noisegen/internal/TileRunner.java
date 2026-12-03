package com.cognitivedynamics.noisegen.internal;

import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Runs a row-major fill as fixed tiles of whole rows on an executor. Internal: this package
 * is not exported.
 *
 * <p>Tile boundaries depend only on the grid size, and every row is computed by the same code
 * as the sequential fill, so the output does not depend on the executor or on scheduling.
 *
 * <p>The calling thread works on tiles too, and it waits only for tiles that another thread
 * has already started. A saturated executor, a direct executor, or a call from inside a
 * {@link ForkJoinPool} worker therefore cannot deadlock the fill. If the executor rejects a
 * helper task, the caller completes the remaining tiles itself.
 */
public final class TileRunner {

    /** Target samples per tile: large enough to amortize scheduling, small enough to balance. */
    static final int TILE_SAMPLES = 8192;

    /** Computes rows {@code [fromRow, toRow)}. */
    @FunctionalInterface
    public interface Rows {
        /**
         * Fills a range of rows.
         *
         * @param fromRow first row, inclusive
         * @param toRow last row, exclusive
         */
        void fill(int fromRow, int toRow);
    }

    private TileRunner() {
    }

    /**
     * Number of rows in each tile for rows of the given length.
     *
     * @param rowLength samples per row
     * @return rows per tile, at least 1
     */
    public static int rowsPerTile(int rowLength) {
        return Math.max(1, TILE_SAMPLES / Math.max(1, rowLength));
    }

    /**
     * Fills {@code rows} rows of {@code rowLength} samples, in parallel where possible.
     *
     * @param rows total rows
     * @param rowLength samples per row, used only to size the tiles
     * @param executor executor for helper tasks
     * @param task the row filler
     * @throws NullPointerException if {@code executor} is null
     */
    public static void run(int rows, int rowLength, Executor executor, Rows task) {
        Objects.requireNonNull(executor, "executor");
        int rowsPerTile = rowsPerTile(rowLength);
        int tiles = (int) (((long) rows + rowsPerTile - 1) / rowsPerTile);
        if (tiles <= 1) {
            if (rows > 0) task.fill(0, rows);
            return;
        }

        AtomicInteger next = new AtomicInteger();
        CountDownLatch done = new CountDownLatch(tiles);
        Throwable[] failures = new Throwable[tiles];
        Runnable worker = () -> {
            for (int tile; (tile = next.getAndIncrement()) < tiles; ) {
                int from = tile * rowsPerTile;
                try {
                    task.fill(from, from + Math.min(rows - from, rowsPerTile));
                } catch (Throwable failure) {
                    failures[tile] = failure;
                } finally {
                    done.countDown();
                }
            }
        };

        int parallelism = executor instanceof ForkJoinPool pool
                ? pool.getParallelism() : Runtime.getRuntime().availableProcessors();
        int helpers = Math.min(tiles - 1, Math.max(1, parallelism));
        for (int i = 0; i < helpers; i++) {
            try {
                executor.execute(worker);
            } catch (RejectedExecutionException rejected) {
                break;
            }
        }
        worker.run();
        awaitUninterruptibly(done);

        // Report the failure of the lowest tile, which is the one a sequential fill meets first.
        for (Throwable failure : failures) {
            if (failure == null) continue;
            if (failure instanceof RuntimeException runtime) throw runtime;
            if (failure instanceof Error error) throw error;
            throw new IllegalStateException(failure);
        }
    }

    private static void awaitUninterruptibly(CountDownLatch latch) {
        boolean interrupted = false;
        while (true) {
            try {
                latch.await();
                break;
            } catch (InterruptedException e) {
                interrupted = true;
            }
        }
        if (interrupted) Thread.currentThread().interrupt();
    }
}
