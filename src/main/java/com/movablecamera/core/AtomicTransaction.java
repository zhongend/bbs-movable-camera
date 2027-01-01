package com.movablecamera.core;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Minimal LIFO compensation-based atomic transaction, free of BBS/Minecraft types.
 *
 * <p>Callers register compensating cleanup actions via {@link #onRollback(Runnable)} BEFORE or AS each
 * irreversible mutation is performed (so a step that fails halfway through still has its partial
 * allocations cleaned up). On success call {@link #commit()} to discard cleanups. On failure call
 * {@link #rollback(Throwable)} which runs every remaining cleanup in reverse order, attaches any
 * cleanup failure as a suppressed exception on the original failure, and never abandons remaining
 * cleanups. Cleanups are expected to be idempotent (safe to invoke for an item that was never attached).</p>
 */
public final class AtomicTransaction
{
    private final Deque<Runnable> cleanups = new ArrayDeque<>();
    private boolean committed;
    private boolean rolledBack;

    public void onRollback(Runnable cleanup)
    {
        if (this.committed || this.rolledBack)
        {
            throw new IllegalStateException("Cannot register rollback on a finished transaction");
        }

        if (cleanup != null)
        {
            this.cleanups.push(cleanup);
        }
    }

    public boolean isCommitted()
    {
        return this.committed;
    }

    public boolean isRolledBack()
    {
        return this.rolledBack;
    }

    public int pendingCleanupCount()
    {
        return this.cleanups.size();
    }

    public void commit()
    {
        this.cleanups.clear();
        this.committed = true;
    }

    /** Runs all pending compensations in LIFO order; cleanup errors become suppressed on cause. */
    public void rollback(Throwable cause)
    {
        if (this.committed)
        {
            return;
        }

        RuntimeException cleanupFailure = null;

        while (!this.cleanups.isEmpty())
        {
            Runnable cleanup = this.cleanups.pop();

            try
            {
                cleanup.run();
            }
            catch (RuntimeException ex)
            {
                if (cleanupFailure == null)
                {
                    cleanupFailure = new IllegalStateException("One or more atomic rollback steps failed", ex);
                }
                else
                {
                    cleanupFailure.addSuppressed(ex);
                }
            }
        }

        this.rolledBack = true;

        if (cleanupFailure != null && cause != null)
        {
            cause.addSuppressed(cleanupFailure);
        }
    }
}
