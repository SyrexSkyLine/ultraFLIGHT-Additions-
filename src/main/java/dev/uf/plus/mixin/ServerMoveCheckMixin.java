package dev.uf.plus.mixin;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Stops vanilla from rubber-banding / kicking free flight ("moved too quickly", "flying is not enabled"). */
@Mixin(ServerGamePacketListenerImpl.class)
public class ServerMoveCheckMixin {
    @Redirect(method = "handleMovePlayer", require = 0, at = @At(value = "INVOKE", target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;isSingleplayerOwner()Z"))
    private boolean ufplus$noSpeedCheck(ServerGamePacketListenerImpl self) { return true; }

    @Redirect(method = {"handleMovePlayer", "tick"}, require = 0, at = @At(value = "INVOKE", target = "Lnet/minecraft/server/MinecraftServer;isFlightAllowed()Z"))
    private boolean ufplus$allowFlight(MinecraftServer server) { return true; }
}
