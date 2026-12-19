package com.example.fixmod;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

public final class FixModClient implements ClientModInitializer {
    private static final KeyBinding.Category CATEGORY =
            KeyBinding.Category.create(Identifier.of("fixmod", "main"));

    private KeyBinding aimKey;
    private KeyBinding hitKey;
    private KeyBinding safeKey;

    @Override
    public void onInitializeClient() {
        FixModConfig.load();
        System.out.println("[FixMod] role=" + FixModConfig.role());

        aimKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.fixmod.aim", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_F6, CATEGORY));
        hitKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.fixmod.hit", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_F7, CATEGORY));
        safeKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.fixmod.panic", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_F9, CATEGORY));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (aimKey.wasPressed()) {
                if (FixModConfig.isFix()) {
                    FixModConfig.get().aimbotEnabled = !FixModConfig.get().aimbotEnabled;
                    FixModConfig.save();
                    if (client.player != null) client.player.sendMessage(Text.literal("[FixMod] Aimbot: "
                            + (FixModConfig.get().aimbotEnabled ? "ON" : "OFF")), true);
                }
            }
            while (hitKey.wasPressed()) {
                if (FixModConfig.isFix()) {
                    FixModConfig.get().autoHitEnabled = !FixModConfig.get().autoHitEnabled;
                    FixModConfig.save();
                    if (client.player != null) client.player.sendMessage(Text.literal("[FixMod] Auto-Hit: "
                            + (FixModConfig.get().autoHitEnabled ? "ON" : "OFF")), true);
                }
            }
            while (safeKey.wasPressed()) TransferManager.activate(client);

            if (FixModConfig.isFix()) AimBot.tick(client);
            else if (FixModConfig.isClean()) TransferManager.poll(client);
        });
    }
}
