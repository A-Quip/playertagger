package com.aquip.playertagger.client.compat;

/** Version-independent view of a registered keybinding. */
public interface KeyHandle {

    /** Drains one queued press; call in a loop until it returns false. */
    boolean wasPressed();
}
