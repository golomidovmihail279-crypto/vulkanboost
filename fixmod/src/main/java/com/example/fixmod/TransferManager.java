package com.example.fixmod;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.multiplayer.ConnectScreen;
import net.minecraft.client.network.ServerAddress;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.util.WorldSavePath;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

public final class TransferManager {
    private static final Gson GSON = new GsonBuilder().create();
    private static final Path FILE = Path.of(System.getProperty("user.home"), ".fixmod_transfer.json");
    private static final long MAX_AGE_MS = 120_000L;
    private static boolean connecting;

    private record Handoff(String type, String value, long createdAt) {}

    private TransferManager() {}

    public static void activate(MinecraftClient client) {
        if (!FixModConfig.isFix() || client.world == null) return;

        Handoff handoff;
        if (client.isInSingleplayer()) {
            IntegratedServer server = client.getServer();
            if (server == null) return;
            String folder = server.getSavePath(WorldSavePath.ROOT).getFileName().toString();
            handoff = new Handoff("SP", folder, System.currentTimeMillis());
            server.save(true, true, false);
        } else {
            ServerInfo info = client.getCurrentServerEntry();
            if (info == null || info.address == null || info.address.isBlank()) return;
            handoff = new Handoff("MP", info.address, System.currentTimeMillis());
        }

        try {
            Files.createDirectories(FILE.getParent());
            Path temp = FILE.resolveSibling(FILE.getFileName() + ".tmp");
            Files.writeString(temp, GSON.toJson(handoff));
            Files.move(temp, FILE, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            FixModConfig.save();
        } catch (IOException exception) {
            System.err.println("[FixMod] Handoff write failed: " + exception.getMessage());
            return;
        }

        client.execute(() -> client.disconnect(new TitleScreen(), false, false));
        Thread closer = new Thread(() -> {
            try { Thread.sleep(1500L); } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
                return;
            }
            client.execute(client::stop);
        }, "FixMod-Graceful-Exit");
        closer.setDaemon(true);
        closer.start();
    }

    public static void poll(MinecraftClient client) {
        if (!FixModConfig.isClean() || client.world != null || connecting || !Files.isRegularFile(FILE)) return;
        try {
            if (System.currentTimeMillis() - Files.getLastModifiedTime(FILE).toMillis() > MAX_AGE_MS) {
                Files.deleteIfExists(FILE);
                return;
            }
            Handoff handoff = GSON.fromJson(Files.readString(FILE), Handoff.class);
            if (handoff == null || handoff.value() == null || handoff.createdAt() <= 0
                    || System.currentTimeMillis() - handoff.createdAt() > MAX_AGE_MS) {
                Files.deleteIfExists(FILE);
                return;
            }
            Files.deleteIfExists(FILE);
            connecting = true;
            Thread connector = new Thread(() -> {
                try { Thread.sleep("MP".equals(handoff.type()) ? 6500L : 2500L); }
                catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
                client.execute(() -> {
                    try {
                        if ("MP".equals(handoff.type())) {
                            ServerAddress address = ServerAddress.parse(handoff.value());
                            ServerInfo info = new ServerInfo("FixMod transfer", handoff.value(),
                                    ServerInfo.ServerType.OTHER);
                            ConnectScreen.connect(new TitleScreen(), client, address, info, false, null);
                        } else if ("SP".equals(handoff.type())) {
                            client.createIntegratedServerLoader().start(handoff.value(), () -> {});
                        }
                    } catch (RuntimeException exception) {
                        System.err.println("[FixMod] Handoff connect failed: " + exception.getMessage());
                    } finally {
                        connecting = false;
                    }
                });
            }, "FixMod-Connect");
            connector.setDaemon(true);
            connector.start();
        } catch (IOException exception) {
            System.err.println("[FixMod] Handoff read failed: " + exception.getMessage());
        }
    }
}
