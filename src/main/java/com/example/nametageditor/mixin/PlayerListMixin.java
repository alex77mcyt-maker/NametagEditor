package com.example.nametageditor.mixin;

import com.example.nametageditor.Nicks;
import com.example.nametageditor.Settings;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Lets commands such as /tp and /msg target a nickname. Real names always win. */
@Mixin(PlayerList.class)
public abstract class PlayerListMixin {
    @Inject(method = "getPlayerByName", at = @At("RETURN"), cancellable = true)
    private void nametageditor$byNickname(String name, CallbackInfoReturnable<ServerPlayer> cir) {
        if (cir.getReturnValue() != null || !Settings.config.nicknameCommandTargets) return;
        ServerPlayer match = Nicks.findByNickname(((PlayerList) (Object) this).getPlayers(), name);
        if (match != null) cir.setReturnValue(match);
    }
}
