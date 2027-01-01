package com.movablecamera.core;

/**
 * Pure input-ownership state machine for the placement preview. It owns two invariants:
 *
 * <ol>
 *   <li><b>Keyboard / Enter:</b> focus state is sampled at the earliest dispatch point (before child
 *       inputs handle the key). If an input was editing when Enter started, that single physical press
 *       only finishes editing and is consumed — it can never confirm the preset later in the same
 *       dispatch pass (after {@code UINumericInput} unfocuses itself). Latching from PRESS until
 *       RELEASE also guarantees main Enter + keypad Enter or duplicate handler delivery cannot call
 *       confirm twice for one press, and key-repeat never confirms repeatedly.</li>
 *   <li><b>Mouse drag ownership:</b> at most one drag operation is active at a time (Gizmo move or
 *       view orbit/pan). It records the initiating mouse button, rejects competing button presses
 *       until it ends, and only ends when the matching button is released (or {@link #reset()}).</li>
 * </ol>
 *
 * <p>Free of GLFW/BBS/Minecraft types so plain-JVM tests exercise the exact production state machine.</p>
 */
public final class PlacementInputGuard
{
    /* Key action kinds (mapped from UIContext's KeyAction by the caller). */
    public static final int KEY_RELEASE = 0;
    public static final int KEY_PRESS = 1;
    public static final int KEY_REPEAT = 2;

    /* Key decisions. */
    public static final int DECISION_PASS = 0;
    public static final int DECISION_FINISH_EDIT = 1;
    public static final int DECISION_CONFIRM = 2;
    public static final int DECISION_UNFOCUS = 3;
    public static final int DECISION_CONSUME = 4;

    /* Drag owners. */
    public static final int OWNER_NONE = 0;
    public static final int OWNER_GIZMO = 1;
    public static final int OWNER_VIEW = 2;

    private boolean enterLatched;

    private int owner = OWNER_NONE;
    private int ownerButton = -1;

    public boolean isEnterLatched()
    {
        return this.enterLatched;
    }

    /**
     * Process a key event at the earliest placement input entry point.
     *
     * @param enterKey        whether the key is main Enter or keypad Enter
     * @param escapeKey       whether the key is Escape
     * @param action          {@link #KEY_PRESS}, {@link #KEY_REPEAT} or {@link #KEY_RELEASE}
     * @param focusedAtStart  whether a UI input/element held focus when this key dispatch began
     */
    public int onKey(boolean enterKey, boolean escapeKey, int action, boolean focusedAtStart)
    {
        if (enterKey)
        {
            if (action == KEY_RELEASE)
            {
                this.enterLatched = false;
                return DECISION_PASS;
            }

            if (this.enterLatched)
            {
                return DECISION_CONSUME;
            }

            this.enterLatched = true;

            if (focusedAtStart)
            {
                /* Finish coordinate edit (caller unfocuses/commits input), consume key, never confirm. */
                return DECISION_FINISH_EDIT;
            }

            return action == KEY_PRESS ? DECISION_CONFIRM : DECISION_CONSUME;
        }

        if (action == KEY_PRESS)
        {
            this.enterLatched = false;
        }

        if (escapeKey && action == KEY_PRESS)
        {
            return focusedAtStart ? DECISION_UNFOCUS : DECISION_PASS;
        }

        return DECISION_PASS;
    }

    public boolean isDragging()
    {
        return this.owner != OWNER_NONE;
    }

    public int owner()
    {
        return this.owner;
    }

    public int ownerButton()
    {
        return this.ownerButton;
    }

    /** Attempt to begin an exclusive drag. Rejected while any other drag is active. */
    public boolean beginDrag(int newOwner, int button)
    {
        if (this.owner != OWNER_NONE || newOwner == OWNER_NONE)
        {
            return false;
        }

        this.owner = newOwner;
        this.ownerButton = button;

        return true;
    }

    /** Release only ends the active drag when {@code button} matches its initiating button. */
    public boolean releaseButton(int button)
    {
        if (this.owner == OWNER_NONE || button != this.ownerButton)
        {
            return false;
        }

        resetDrag();

        return true;
    }

    /** Force-end drag ownership (Esc, cancel, invalid target, cleanup). Keeps Enter latch untouched. */
    public void resetDrag()
    {
        this.owner = OWNER_NONE;
        this.ownerButton = -1;
    }

    /** Full reset for teardown/reuse. */
    public void reset()
    {
        this.enterLatched = false;
        resetDrag();
    }
}
