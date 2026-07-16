package com.aquip.playertagger.family.v1_19_4;

import com.aquip.playertagger.client.compat.ButtonHandle;
import com.aquip.playertagger.client.compat.Msg;
import com.aquip.playertagger.client.compat.ScreenHost;
import com.aquip.playertagger.client.compat.TextFieldHandle;
import com.aquip.playertagger.client.gui.TaggerConfigLogic;
import com.aquip.playertagger.client.gui.TaggerDrawer;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.Text;

/**
 * The config screen for Minecraft 1.19.3–1.19.4: MatrixStack rendering, builder-style
 * buttons, {@code addDrawableChild}, {@code close()}. All behaviour lives in the
 * shared {@link TaggerConfigLogic}; this class only adapts it to this version's
 * screen and widget APIs.
 */
public class TaggerScreen extends Screen implements ScreenHost {

    private final Screen parent;
    private final TaggerConfigLogic logic = new TaggerConfigLogic(this);

    public TaggerScreen(Screen parent) {
        super(Text.literal("Player Tagger"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        logic.init();
    }

    @Override
    public int screenWidth() {
        return this.width;
    }

    @Override
    public int screenHeight() {
        return this.height;
    }

    @Override
    public int fontHeight() {
        return this.textRenderer.fontHeight;
    }

    @Override
    public String selfUsername() {
        return this.client != null ? this.client.getSession().getUsername() : "";
    }

    @Override
    public TextFieldHandle addField(int x, int y, int width, int height, Msg label) {
        final TextFieldWidget field = new TextFieldWidget(this.textRenderer, x, y, width, height, Compat.text(label));
        addDrawableChild(field);
        return new TextFieldHandle() {
            @Override
            public void setMaxLength(int length) {
                field.setMaxLength(length);
            }

            @Override
            public void setText(String text) {
                field.setText(text);
            }

            @Override
            public String getText() {
                return field.getText();
            }
        };
    }

    @Override
    public ButtonHandle addButton(int x, int y, int width, int height, Msg label, Runnable onPress) {
        final ButtonWidget button = addDrawableChild(ButtonWidget.builder(Compat.text(label), b -> onPress.run())
                .dimensions(x, y, width, height)
                .build());
        return new ButtonHandle() {
            @Override
            public void setLabel(Msg msg) {
                button.setMessage(Compat.text(msg));
            }

            @Override
            public void setVisible(boolean visible) {
                button.visible = visible;
            }
        };
    }

    @Override
    public void closeScreen() {
        this.close();
    }

    @Override
    public void render(MatrixStack matrices, int mouseX, int mouseY, float delta) {
        renderBackground(matrices);
        super.render(matrices, mouseX, mouseY, delta);
        final MatrixStack ms = matrices;
        logic.renderContent(new TaggerDrawer() {
            @Override
            public void drawCenteredText(Msg text, int centerX, int y, int color) {
                TaggerScreen.drawCenteredTextWithShadow(ms, TaggerScreen.this.textRenderer, Compat.text(text), centerX, y, color);
            }

            @Override
            public void drawText(Msg text, int x, int y, int color) {
                TaggerScreen.drawTextWithShadow(ms, TaggerScreen.this.textRenderer, Compat.text(text), x, y, color);
            }
        });
    }

    @Override
    public void close() {
        logic.onClose();
        if (this.client != null) {
            this.client.setScreen(parent);
        }
    }
}
