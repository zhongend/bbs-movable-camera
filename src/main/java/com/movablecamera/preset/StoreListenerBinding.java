package com.movablecamera.preset;

import java.util.function.BooleanSupplier;

/**
 * Idempotent lifecycle binding between a UI view and a {@link PresetStore} listener.
 *
 * <p>Guarantees the underlying store listener is added at most once and removed reliably:
 * repeated {@link #attach()} calls never double-register, repeated {@link #detach()} calls never
 * fail, and re-attaching after detach (view reopened) registers exactly once again.</p>
 *
 * <p>The wrapper also guards every store callback with {@code aliveCheck}: if the owning window
 * was closed/detached without invoking child onRemove callbacks (a BBS behavior for ancestor
 * overlay removal), the stale listener unregisters itself on the very next store event instead of
 * refreshing a closed window.</p>
 */
public final class StoreListenerBinding
{
    private final PresetStore store;
    private final Runnable onChange;
    private final BooleanSupplier aliveCheck;
    private final Runnable wrapper;
    private boolean bound;

    public StoreListenerBinding(PresetStore store, Runnable onChange, BooleanSupplier aliveCheck)
    {
        if (store == null || onChange == null)
        {
            throw new IllegalArgumentException("Store and callback are required");
        }

        this.store = store;
        this.onChange = onChange;
        this.aliveCheck = aliveCheck != null ? aliveCheck : () -> true;

        this.wrapper = () ->
        {
            boolean alive = this.bound;

            if (alive)
            {
                try
                {
                    alive = this.aliveCheck.getAsBoolean();
                }
                catch (RuntimeException e)
                {
                    alive = false;
                }
            }

            if (!alive)
            {
                /* Closed/detached window: never refresh it and clean ourselves out of the store. */
                detach();
                return;
            }

            this.onChange.run();
        };
    }

    public void attach()
    {
        if (!this.bound)
        {
            this.bound = true;
            this.store.addListener(this.wrapper);
        }
    }

    public void detach()
    {
        if (this.bound)
        {
            this.bound = false;
            this.store.removeListener(this.wrapper);
        }
    }

    public boolean isBound()
    {
        return this.bound;
    }
}
