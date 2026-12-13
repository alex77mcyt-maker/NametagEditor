package com.example.nametageditor.mixin;

import com.example.nametageditor.Nicks;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Player.class)
public abstract class PlayerMixin {
    @Inject(method = "getDisplayName", at = @At("HEAD"), cancellable = true)
    private void nametageditor$displayName(CallbackInfoReturnable<Component> cir) {
        if ((Object) this instanceof ServerPlayer p) {
            String nick = Nicks.nickname(p.getUUID());
            if (!nick.isBlank()) cir.setReturnValue(Component.literal(nick));
        }
    }
}
