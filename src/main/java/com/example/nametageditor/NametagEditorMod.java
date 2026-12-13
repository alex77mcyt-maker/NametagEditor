package com.example.nametageditor;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.*;
import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

public final class NametagEditorMod implements ModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("nametageditor");

    @Override
    public void onInitialize() {
        Settings.load();
        ServerLifecycleEvents.SERVER_STARTING.register(s -> { Settings.load(); Nicks.load(); });
        ServerLifecycleEvents.SERVER_STOPPING.register(s -> Nicks.save());
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> Nicks.handleJoin(server, handler.getPlayer()));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> Gui.forget(handler.getPlayer()));
        ServerMessageEvents.ALLOW_CHAT_MESSAGE.register((message, sender, params) -> !Gui.handleChat(sender, message.signedContent().trim()));
        ServerMessageEvents.ALLOW_GAME_MESSAGE.register((server, message, overlay) -> replaceJoinQuit(server, message));
        registerCommands();
    }

    private static boolean replaceJoinQuit(MinecraftServer server, Component message) {
        if (!Settings.config.joinQuitMessageEnabled || !(message.getContents() instanceof TranslatableContents t)) return true;
        String format;
        if (t.getKey().startsWith("multiplayer.player.joined")) format = Settings.config.joinFormat;
        else if (t.getKey().equals("multiplayer.player.left")) format = Settings.config.quitFormat;
        else return true;
        String name = t.getArgs()[0] instanceof Component c ? c.getString() : String.valueOf(t.getArgs()[0]);
        server.getPlayerList().broadcastSystemMessage(
            Component.literal(format.replace("%name%", name)).withStyle(ChatFormatting.YELLOW), false);
        return false;
    }

    public static boolean isAdmin(ServerPlayer p) {
        return p.level().getServer().getPlayerList().isOp(p.nameAndId());
    }

    public static boolean canEdit(ServerPlayer editor, UUID target) {
        return editor == null || isAdmin(editor) || editor.getUUID().equals(target);
    }

    public static NameAndId resolve(MinecraftServer server, String token) {
        ServerPlayer online = Nicks.findByNickname(server.getPlayerList().getPlayers(), token);
        if (online == null) online = server.getPlayerList().getPlayerByName(token);
        if (online != null) return online.nameAndId();
        return server.services().nameToIdCache().get(token).orElse(null);
    }

    private static void say(CommandSourceStack src, String key, String... pairs) {
        Component text = Component.literal(Settings.tr(key, pairs));
        src.sendSuccess(() -> text, false);
    }

    private void registerCommands() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, env) -> {
            dispatcher.register(literal("nick")
                .executes(c -> { say(c.getSource(), "messages.usage.nick"); return 1; })
                .then(argument("name", StringArgumentType.word())
                    .suggests((c, b) -> SharedSuggestionProvider.suggest(List.of("clear"), b))
                    .executes(this::nick)));
            for (String root : List.of("nametag", "nametageditor")) {
                var cmd = literal(root).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayer();
                    if (p == null) say(c.getSource(), "messages.usage.nametag");
                    else Gui.openMain(p);
                    return 1;
                });
                cmd.then(literal("gui")
                    .executes(c -> {
                        ServerPlayer p = c.getSource().getPlayer();
                        if (p == null) say(c.getSource(), "messages.error.players-only-gui");
                        else Gui.openMain(p);
                        return 1;
                    })
                    .then(player().executes(c -> {
                        ServerPlayer p = c.getSource().getPlayer();
                        NameAndId target = resolve(c.getSource().getServer(), StringArgumentType.getString(c, "player"));
                        if (p == null) say(c.getSource(), "messages.error.players-only-gui");
                        else if (!isAdmin(p)) say(c.getSource(), "messages.error.no-permission");
                        else if (target == null) say(c.getSource(), "messages.error.player-not-found");
                        else Gui.openEditor(p, target.id(), 0);
                        return 1;
                    })));
                cmd.then(literal("reload").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayer();
                    if (p != null && !isAdmin(p)) { say(c.getSource(), "messages.error.no-permission"); return 0; }
                    Settings.load();
                    Nicks.load();
                    MinecraftServer server = c.getSource().getServer();
                    server.getPlayerList().getPlayers().forEach(o -> Nicks.refresh(server, o));
                    say(c.getSource(), "messages.reloaded");
                    return 1;
                }));
                cmd.then(literal("set").then(player().then(argument("value", StringArgumentType.word())
                    .executes(c -> edit(c, "set")))));
                cmd.then(literal("skin").then(player().then(argument("value", StringArgumentType.word())
                    .executes(c -> edit(c, "skin")))));
                cmd.then(literal("clear").then(player().executes(c -> edit(c, "clear"))));
                cmd.then(literal("info").then(player().executes(c -> edit(c, "info"))));
                dispatcher.register(cmd);
            }
        });
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> player() {
        return argument("player", StringArgumentType.word()).suggests((c, b) -> {
            ServerPlayer p = c.getSource().getPlayer();
            List<String> names = p != null && !isAdmin(p) ? List.of(Nicks.visibleName(p))
                : c.getSource().getServer().getPlayerList().getPlayers().stream().map(Nicks::visibleName).distinct().toList();
            return SharedSuggestionProvider.suggest(names, b);
        });
    }

    private int nick(CommandContext<CommandSourceStack> c) {
        ServerPlayer p = c.getSource().getPlayer();
        if (p == null) { say(c.getSource(), "messages.error.players-only-nick"); return 0; }
        String value = StringArgumentType.getString(c, "name");
        try {
            if (value.equalsIgnoreCase("clear")) {
                Nicks.clearNickname(c.getSource().getServer(), p.nameAndId());
                say(c.getSource(), "messages.nick-cleared");
            } else {
                Nicks.setNickname(c.getSource().getServer(), p.nameAndId(), value);
                say(c.getSource(), "messages.nick-set-self", "nickname", value);
            }
        } catch (IllegalArgumentException e) {
            say(c.getSource(), e.getMessage());
        }
        return 1;
    }

    private static int edit(CommandContext<CommandSourceStack> c, String action) {
        CommandSourceStack src = c.getSource();
        MinecraftServer server = src.getServer();
        String token = StringArgumentType.getString(c, "player");
        NameAndId target = resolve(server, token);
        if (target == null) { say(src, "messages.error.player-not-found"); return 0; }
        if (!canEdit(src.getPlayer(), target.id())) {
            say(src, action.equals("info") ? "messages.error.self-only-view" : "messages.error.self-only-edit");
            return 0;
        }
        try {
            switch (action) {
                case "set" -> {
                    String value = StringArgumentType.getString(c, "value");
                    Nicks.setNickname(server, target, value);
                    say(src, "messages.nick-set-other", "player", token, "nickname", value);
                }
                case "clear" -> {
                    Nicks.clearNickname(server, target);
                    say(src, "messages.nick-cleared-other", "player", token);
                }
                case "skin" -> {
                    String value = StringArgumentType.getString(c, "value");
                    if (value.equalsIgnoreCase("clear")) {
                        Nicks.clearSkin(server, target);
                        say(src, "messages.skin-cleared", "player", token);
                    } else {
                        Nicks.setSkin(server, target, value);
                        say(src, "messages.skin-set", "player", token, "skin", value);
                    }
                }
                default -> {
                    String nick = Nicks.nickname(target.id()), skin = Nicks.skin(target.id());
                    say(src, "messages.info.player", "player", token);
                    say(src, "messages.info.nickname", "value", nick.isBlank() ? Settings.tr("messages.none.nickname") : nick);
                    say(src, "messages.info.skin", "value", skin.isBlank() ? Settings.tr("messages.none.skin") : skin);
                }
            }
        } catch (IllegalArgumentException e) {
            say(src, e.getMessage());
        }
        return 1;
    }
}
