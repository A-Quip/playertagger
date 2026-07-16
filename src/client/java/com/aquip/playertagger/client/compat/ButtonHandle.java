package com.aquip.playertagger.client.compat;

/** Version-independent view of a button widget on the config screen. */
public interface ButtonHandle {

    void setLabel(Msg label);

    void setVisible(boolean visible);
}
