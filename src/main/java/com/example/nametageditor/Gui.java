package com.example.nametageditor;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.ResolvableProfile;
import java.util.*;
import java.util.function.IntConsumer;
import static com.example.nametageditor.Settings.tr;

public final class Gui {
    private enum Type { SET_NICK, SET_SKIN, OPEN_BY_NAME }
    private record Input(Type type, UUID target, int page) {}
    private record Entry(UUID id, String name, boolean online) {}
    private static final Map<UUID, Input> inputs = new HashMap<>();

    /** A chest that only reports clicks; items can never be taken. */
    private static final class Menu extends ChestMenu {
        private final IntConsumer onClick;

        Menu(MenuType<?> type, int id, Inventory inv, SimpleContainer box, int rows, IntConsumer onClick) {
            super(type, id, inv, box, rows);
            this.onClick = onClick;
        }

        @Override
        public void clicked(int slot, int button, ClickType type, Player player) {
            sendAllDataToRemote();
            if (type == ClickType.PICKUP && slot >= 0 && slot < getRowCount() * 9) onClick.accept(slot);
        }

        @Override
        public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }
    }

    private static void open(ServerPlayer p, MenuType<?> type, int rows, String title, SimpleContainer box, IntConsumer click) {
        p.openMenu(new SimpleMenuProvider((id, inv, pl) -> new Menu(type, id, inv, box, rows, click), Component.literal(title)));
    }

    private static ItemStack item(Item item, String name, String... lore) {
        ItemStack stack = new ItemStack(item);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        stack.set(DataComponents.LORE, new ItemLore(Arrays.stream(lore).<Component>map(Component::literal).toList()));
        return stack;
    }

    public static void openMain(ServerPlayer p) {
        boolean admin = NametagEditorMod.isAdmin(p);
        SimpleContainer box = new SimpleContainer(27);
        box.setItem(11, item(Items.NAME_TAG, tr("gui.main.self-title"), tr("gui.main.self-lore")));
        if (admin) {
            box.setItem(15, item(Items.PLAYER_HEAD, tr("gui.main.manage-title"), tr("gui.main.manage-lore")));
            box.setItem(22, item(Items.WRITABLE_BOOK, tr("gui.main.by-name-title"), tr("gui.main.by-name-lore")));
        } else {
            box.setItem(15, item(Items.BARRIER, tr("gui.main.admin-only-title"), tr("gui.main.admin-only-lore")));
        }
        open(p, MenuType.GENERIC_9x3, 3, tr("gui.main-title"), box, slot -> {
            if (slot == 11) openEditor(p, p.getUUID(), 0);
            else if (slot == 15 && NametagEditorMod.isAdmin(p)) openList(p, 0);
            else if (slot == 22 && NametagEditorMod.isAdmin(p)) ask(p, Type.OPEN_BY_NAME, null, 0, "open-by-name");
        });
    }

    private static List<Entry> entries(MinecraftServer server) {
        Map<UUID, Entry> map = new HashMap<>();
        Nicks.all().forEach((id, i) -> map.put(id, new Entry(id, i.name() == null ? id.toString() : i.name(), false)));
        for (ServerPlayer o : server.getPlayerList().getPlayers())
            map.put(o.getUUID(), new Entry(o.getUUID(), o.getGameProfile().name(), true));
        return map.values().stream().sorted(Comparator.comparing((Entry e) -> !e.online())
            .thenComparing(Entry::name, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    private static void openList(ServerPlayer p, int requested) {
        if (!NametagEditorMod.isAdmin(p)) { openEditor(p, p.getUUID(), 0); return; }
        List<Entry> all = entries(p.level().getServer());
        int max = Math.max(0, (all.size() - 1) / 45);
        int page = Math.max(0, Math.min(max, requested));
        List<Entry> shown = all.subList(page * 45, Math.min(all.size(), page * 45 + 45));
        SimpleContainer box = new SimpleContainer(54);
        for (int i = 0; i < shown.size(); i++) {
            Entry e = shown.get(i);
            String nick = Nicks.nickname(e.id());
            ItemStack head = item(Items.PLAYER_HEAD, tr("gui.player-edit-name", "name", e.name()),
                tr("gui.player-nick-line", "nick", nick.isBlank() ? tr("messages.none.nick-short") : nick),
                tr(e.online() ? "gui.status.online" : "gui.status.offline"));
            head.set(DataComponents.PROFILE, ResolvableProfile.createUnresolved(e.id()));
            box.setItem(i, head);
        }
        box.setItem(45, item(Items.ARROW, tr("gui.button.back-title"), tr("gui.button.back-main-lore")));
        if (page > 0) box.setItem(48, item(Items.ARROW, tr("gui.button.prev-title")));
        if (page < max) box.setItem(50, item(Items.ARROW, tr("gui.button.next-title")));
        box.setItem(53, item(Items.WRITABLE_BOOK, tr("gui.main.by-name-title"), tr("gui.player-list.by-name-lore")));
        String title = tr("gui.player-list-title", "page", String.valueOf(page + 1), "max", String.valueOf(max + 1));
        open(p, MenuType.GENERIC_9x6, 6, title, box, slot -> {
            if (!NametagEditorMod.isAdmin(p)) p.closeContainer();
            else if (slot < shown.size()) openEditor(p, shown.get(slot).id(), page);
            else if (slot == 45) openMain(p);
            else if (slot == 48 && page > 0) openList(p, page - 1);
            else if (slot == 50 && page < max) openList(p, page + 1);
            else if (slot == 53) ask(p, Type.OPEN_BY_NAME, null, page, "open-by-name");
        });
    }

    private static NameAndId target(ServerPlayer editor, UUID id) {
        MinecraftServer server = editor.level().getServer();
        ServerPlayer online = server.getPlayerList().getPlayer(id);
        if (online != null) return online.nameAndId();
        Nicks.Identity known = Nicks.get(id);
        if (known != null && known.name() != null) return new NameAndId(id, known.name());
        return server.services().nameToIdCache().get(id).orElse(new NameAndId(id, id.toString()));
    }

    public static void openEditor(ServerPlayer p, UUID requested, int page) {
        UUID id = NametagEditorMod.canEdit(p, requested) ? requested : p.getUUID();
        NameAndId t = target(p, id);
        String nick = Nicks.nickname(id), skin = Nicks.skin(id);
        SimpleContainer box = new SimpleContainer(45);
        box.setItem(10, item(Items.NAME_TAG, tr("gui.editor.set-nick-title"), tr("gui.editor.set-nick-lore")));
        box.setItem(11, item(Items.BARRIER, tr("gui.editor.clear-nick-title"), tr("gui.editor.clear-nick-lore")));
        box.setItem(13, item(Items.PLAYER_HEAD, tr("gui.editor.set-skin-title"), tr("gui.editor.set-skin-lore")));
        box.setItem(14, item(Items.FEATHER, tr("gui.editor.clear-skin-title"), tr("gui.editor.clear-skin-lore")));
        box.setItem(16, item(Items.BOOK, tr("gui.editor.info-title"),
            tr("gui.editor.info-name", "value", t.name()),
            tr("gui.editor.info-nick", "value", nick.isBlank() ? tr("messages.none.nickname") : nick),
            tr("gui.editor.info-skin", "value", skin.isBlank() ? tr("messages.none.skin") : skin)));
        box.setItem(31, item(Items.ARROW, tr(NametagEditorMod.isAdmin(p) ? "gui.editor.back-list-title" : "gui.editor.back-main-title")));
        open(p, MenuType.GENERIC_9x5, 5, tr("gui.editor-title", "target", t.name()), box, slot -> {
            MinecraftServer server = p.level().getServer();
            if (!NametagEditorMod.canEdit(p, id)) { p.closeContainer(); return; }
            if (slot == 10) ask(p, Type.SET_NICK, id, page, "new-nick");
            else if (slot == 13) ask(p, Type.SET_SKIN, id, page, "new-skin");
            else if (slot == 11) { Nicks.clearNickname(server, t); msg(p, tr("messages.nick-cleared")); openEditor(p, id, page); }
            else if (slot == 14) { Nicks.clearSkin(server, t); msg(p, tr("messages.skin-cleared-self")); openEditor(p, id, page); }
            else if (slot == 31) { if (NametagEditorMod.isAdmin(p)) openList(p, page); else openMain(p); }
        });
    }

    private static void msg(ServerPlayer p, String text) { p.sendSystemMessage(Component.literal(text)); }

    private static void ask(ServerPlayer p, Type type, UUID target, int page, String prompt) {
        inputs.put(p.getUUID(), new Input(type, target, page));
        p.closeContainer();
        msg(p, tr("messages.prompt." + prompt));
    }

    static void forget(ServerPlayer p) { inputs.remove(p.getUUID()); }

    /** Returns true if the chat message was consumed as GUI input. */
    static boolean handleChat(ServerPlayer p, String text) {
        Input in = inputs.remove(p.getUUID());
        if (in == null) return false;
        MinecraftServer server = p.level().getServer();
        boolean cancel = text.equalsIgnoreCase("cancel");
        if (cancel) msg(p, tr("messages.input-cancelled"));
        if (in.type() == Type.OPEN_BY_NAME) {
            NameAndId found = cancel ? null : NametagEditorMod.resolve(server, text);
            if (found != null && NametagEditorMod.isAdmin(p)) openEditor(p, found.id(), in.page());
            else {
                if (!cancel) msg(p, tr("messages.error.player-not-found"));
                openList(p, in.page());
            }
            return true;
        }
        if (!cancel && !NametagEditorMod.canEdit(p, in.target())) {
            msg(p, tr("messages.error.no-permission"));
            return true;
        }
        if (!cancel) {
            NameAndId t = target(p, in.target());
            try {
                boolean clear = text.equalsIgnoreCase("clear");
                if (in.type() == Type.SET_NICK) {
                    if (clear) { Nicks.clearNickname(server, t); msg(p, tr("messages.nick-cleared")); }
                    else { Nicks.setNickname(server, t, text); msg(p, tr("messages.nick-set-self", "nickname", text)); }
                } else {
                    if (clear) { Nicks.clearSkin(server, t); msg(p, tr("messages.skin-cleared-self")); }
                    else { Nicks.setSkin(server, t, text); msg(p, tr("messages.skin-set-self", "skin", text)); }
                }
            } catch (IllegalArgumentException e) {
                msg(p, e.getMessage());
            }
        }
        openEditor(p, in.target(), in.page());
        return true;
    }
}
