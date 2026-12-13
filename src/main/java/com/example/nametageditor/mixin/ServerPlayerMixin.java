package com.example.nametageditor.mixin;

import com.example.nametageditor.Nicks;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerPlayer.class)
public abstract class ServerPlayerMixin {
    @Inject(method = "getTabListDisplayName", at = @At("HEAD"), cancellable = true)
    private void nametageditor$tabName(CallbackInfoReturnable<Component> cir) {
        String nick = Nicks.nickname(((ServerPlayer) (Object) this).getUUID());
        if (!nick.isBlank()) cir.setReturnValue(Component.literal(nick));
    }
}
