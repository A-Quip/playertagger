package com.aquip.playertagger.family.v1_21_9;

import com.aquip.playertagger.client.command.ScrapeTabCore;
import com.aquip.playertagger.client.compat.CompatApi;
import com.aquip.playertagger.client.compat.KeyHandle;
import com.aquip.playertagger.client.compat.Msg;
import com.aquip.playertagger.client.compat.TagColor;
import com.mojang.authlib.GameProfile;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Version support for Minecraft 1.21.9+: keybinding categories are registry objects,
 * client command API v2, record-style GameProfile accessors. Instantiated reflectively
 * by the shared {@code Compats} factory when the running game version matches; every
 * family ships a class with this exact name and shape.
 */
public final class Compat implements CompatApi {

    private static final KeyBinding.Category CATEGORY =
            KeyBinding.Category.create(Identifier.of("playertagger", "general"));

    /** Converts a shared {@link Msg} into this version's {@link Text}. */
    static Text text(Msg msg) {
        MutableText out = Text.literal("");
        for (Msg.Span span : msg.spans()) {
            MutableText part = Text.literal(span.text);
            Formatting formatting = formatting(span.color);
            out.append(formatting != null ? part.formatted(formatting) : part);
        }
        return out;
    }

    private static Formatting formatting(TagColor color) {
        switch (color) {
            case GREEN: return Formatting.GREEN;
            case RED: return Formatting.RED;
            case GRAY: return Formatting.GRAY;
            case DARK_GRAY: return Formatting.DARK_GRAY;
            case AQUA: return Formatting.AQUA;
            case YELLOW: return Formatting.YELLOW;
            default: return null;
        }
    }

    @Override
    public KeyHandle registerKeyBinding(String translationKey, int glfwKeyCode) {
        KeyBinding binding = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                translationKey, InputUtil.Type.KEYSYM, glfwKeyCode, CATEGORY));
        return binding::wasPressed;
    }

    @Override
    public void registerEndTick(Runnable handler) {
        ClientTickEvents.END_CLIENT_TICK.register(client -> handler.run());
    }

    @Override
    public boolean isInGame() {
        return MinecraftClient.getInstance().player != null;
    }

    @Override
    public void runOnClient(Runnable task) {
        MinecraftClient.getInstance().execute(task);
    }

    @Override
    public void sendActionBar(Msg message) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player != null) {
            client.player.sendMessage(text(message), true);
        }
    }

    @Override
    public void openConfigScreen() {
        MinecraftClient client = MinecraftClient.getInstance();
        client.setScreen(new TaggerScreen(client.currentScreen));
    }

    @Override
    public void registerScrapeTabCommand() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(ClientCommandManager.literal("playertagger:ScrapeTab")
                        .executes(ctx -> runScrapeTab(ctx.getSource()))));
    }

    private static int runScrapeTab(FabricClientCommandSource source) {
        ClientPlayNetworkHandler handler = source.getClient().getNetworkHandler();
        if (handler == null) {
            source.sendError(Text.literal("Player Tagger: not connected to a server."));
            return 0;
        }
        List<String[]> players = new ArrayList<>();
        for (PlayerListEntry entry : handler.getListedPlayerListEntries()) {
            GameProfile profile = entry.getProfile();
            if (profile == null) {
                continue;
            }
            UUID id = profile.id();
            players.add(new String[]{profile.name(), id == null ? "" : id.toString()});
        }
        ScrapeTabCore.Outcome outcome = ScrapeTabCore.scrape(players);
        if (outcome.ok) {
            source.sendFeedback(Text.literal(outcome.message).formatted(Formatting.GREEN));
        } else {
            source.sendError(Text.literal(outcome.message));
        }
        return outcome.ok ? outcome.count : 0;
    }
}
