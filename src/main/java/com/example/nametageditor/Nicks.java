package com.example.nametageditor;

import com.example.nametageditor.mixin.PlayerAccessor;
import com.google.common.collect.ImmutableMultimap;
import com.google.gson.reflect.TypeToken;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.PropertyMap;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;
import java.io.IOException;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;

public final class Nicks {
    public record Identity(String nickname, String skinSource, String name) {}

    private static final Map<UUID, Identity> identities = new HashMap<>();
    private static final Map<UUID, GameProfile> originals = new HashMap<>();

    public static void load() {
        identities.clear();
        if (!Files.exists(Settings.identitiesFile())) return;
        try {
            Map<UUID, Identity> read = Settings.gson().fromJson(Files.readString(Settings.identitiesFile()),
                new TypeToken<Map<UUID, Identity>>() {}.getType());
            if (read != null) identities.putAll(read);
        } catch (IOException | RuntimeException e) {
            NametagEditorMod.LOG.error("Could not load identities.json", e);
        }
    }

    public static void save() {
        try {
            Files.writeString(Settings.identitiesFile(), Settings.gson().toJson(identities));
        } catch (IOException e) {
            NametagEditorMod.LOG.warn("Could not save identities.json", e);
        }
    }

    public static Identity get(UUID id) { return identities.get(id); }
    public static Map<UUID, Identity> all() { return identities; }

    public static String nickname(UUID id) {
        Identity i = identities.get(id);
        return i == null ? "" : i.nickname();
    }

    public static String skin(UUID id) {
        Identity i = identities.get(id);
        return i == null ? "" : i.skinSource();
    }

    public static String visibleName(ServerPlayer p) {
        String nick = nickname(p.getUUID());
        return nick.isBlank() ? p.getGameProfile().name() : nick;
    }

    public static ServerPlayer findByNickname(Collection<ServerPlayer> players, String token) {
        for (ServerPlayer p : players) {
            String nick = nickname(p.getUUID());
            if (!nick.isBlank() && nick.equalsIgnoreCase(token)) return p;
        }
        return null;
    }

    public static void setNickname(MinecraftServer server, NameAndId target, String nick) {
        int max = Math.max(1, Settings.config.maxNicknameLength);
        if (nick == null || nick.isBlank()) throw error("messages.error.nickname-empty");
        if (nick.length() > max) throw new IllegalArgumentException(
            Settings.tr("messages.error.nickname-too-long", "max", String.valueOf(max)));
        if (!Pattern.matches(Settings.config.nicknamePattern, nick)) throw error("messages.error.nickname-invalid-chars");
        if (!Settings.config.allowDuplicateNicknames && identities.entrySet().stream()
                .anyMatch(e -> !e.getKey().equals(target.id()) && e.getValue().nickname().equalsIgnoreCase(nick)))
            throw error("messages.error.nickname-taken");
        put(target, nick, skin(target.id()));
        refreshName(server, target.id());
    }

    public static void clearNickname(MinecraftServer server, NameAndId target) {
        put(target, "", skin(target.id()));
        refreshName(server, target.id());
    }

    public static void setSkin(MinecraftServer server, NameAndId target, String source) {
        if (source == null || source.isBlank()) throw error("messages.error.skin-empty");
        put(target, nickname(target.id()), source.trim());
        ServerPlayer p = server.getPlayerList().getPlayer(target.id());
        if (p != null) applySkin(server, p);
    }

    public static void clearSkin(MinecraftServer server, NameAndId target) {
        put(target, nickname(target.id()), "");
        ServerPlayer p = server.getPlayerList().getPlayer(target.id());
        GameProfile original = originals.get(target.id());
        if (p != null && original != null) swapProfile(server, p, original);
    }

    public static void handleJoin(MinecraftServer server, ServerPlayer p) {
        originals.put(p.getUUID(), p.getGameProfile());
        Identity i = identities.get(p.getUUID());
        if (i != null) put(new NameAndId(p.getUUID(), p.getGameProfile().name()), i.nickname(), i.skinSource());
        refreshName(server, p.getUUID());
        applySkin(server, p);
    }

    public static void refresh(MinecraftServer server, ServerPlayer p) {
        refreshName(server, p.getUUID());
        applySkin(server, p);
    }

    public static void applySkin(MinecraftServer server, ServerPlayer p) {
        String source = skin(p.getUUID());
        if (!Settings.config.skinOverrideEnabled || source.isBlank()) return;
        UUID id = p.getUUID();
        CompletableFuture.supplyAsync(() -> server.services().profileResolver().fetchByName(source))
            .thenAccept(found -> server.execute(() -> {
                ServerPlayer live = server.getPlayerList().getPlayer(id);
                // Ignore stale lookups if the skin was changed in the meantime.
                if (live == null || found.isEmpty() || !skin(id).equals(source)) return;
                GameProfile own = live.getGameProfile();
                swapProfile(server, live, new GameProfile(id, own.name(),
                    new PropertyMap(ImmutableMultimap.copyOf(found.get().properties()))));
            }));
    }

    private static void swapProfile(MinecraftServer server, ServerPlayer p, GameProfile profile) {
        ((PlayerAccessor) p).nametageditor$setGameProfile(profile);
        server.getPlayerList().broadcastAll(new ClientboundPlayerInfoRemovePacket(List.of(p.getUUID())));
        server.getPlayerList().broadcastAll(ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(List.of(p)));
        // Re-track so other players respawn the entity with the new skin.
        p.level().getChunkSource().removeEntity(p);
        p.level().getChunkSource().addEntity(p);
    }

    private static void put(NameAndId target, String nick, String skin) {
        if (nick.isBlank() && skin.isBlank()) identities.remove(target.id());
        else identities.put(target.id(), new Identity(nick, skin, target.name()));
        save();
    }

    private static void refreshName(MinecraftServer server, UUID id) {
        ServerPlayer p = server.getPlayerList().getPlayer(id);
        if (p != null) server.getPlayerList().broadcastAll(new ClientboundPlayerInfoUpdatePacket(
            ClientboundPlayerInfoUpdatePacket.Action.UPDATE_DISPLAY_NAME, p));
    }

    private static IllegalArgumentException error(String key) {
        return new IllegalArgumentException(Settings.tr(key));
    }
}
