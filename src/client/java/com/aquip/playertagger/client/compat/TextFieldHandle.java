package com.aquip.playertagger.client.compat;

/** Version-independent view of a text field widget on the config screen. */
public interface TextFieldHandle {

    void setMaxLength(int length);

    void setText(String text);

    String getText();
}
