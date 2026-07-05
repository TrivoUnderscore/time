package net.trivo.time.main.events;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.trivo.time.main.TimeSavedData;

import java.util.UUID;

@EventBusSubscriber(modid = "time")
public class ServerTimeEvents {

    @SubscribeEvent
    public static void onPlayerRightClickPlayer(PlayerInteractEvent.EntityInteractSpecific event) {
        if (event.getLevel().isClientSide()) return;
        if (event.getHand() != InteractionHand.MAIN_HAND) return;

        if (!(event.getEntity() instanceof ServerPlayer sourcePlayer)) return;
        if (!(event.getTarget() instanceof ServerPlayer targetPlayer)) return;
        if (sourcePlayer.getUUID().equals(targetPlayer.getUUID())) return;

        Vec3 localPos = event.getLocalPos();
        double eyeHeightOffset = targetPlayer.getEyeHeight();

        if (localPos.y() < eyeHeightOffset - 0.2) return;

        TimeSavedData data = TimeSavedData.get(sourcePlayer.level().getServer());
        UUID sourceUuid = sourcePlayer.getUUID();
        UUID targetUuid = targetPlayer.getUUID();

        long sourceLiveTicks = data.getLiveTicks(sourceUuid);
        long sourceSeconds = sourceLiveTicks / 20;

        if (sourceLiveTicks <= 0 || sourceSeconds <= 0) {
            sourcePlayer.sendSystemMessage(Component.literal("You have no time left to give."));
            return;
        }

        long secondsToTransfer = Math.min(60, sourceSeconds);
        long ticksToTransfer = secondsToTransfer * 20;

        data.setLiveTicks(sourceUuid, sourceLiveTicks - ticksToTransfer);
        data.setLiveTicks(targetUuid, data.getLiveTicks(targetUuid) + ticksToTransfer);

        sourcePlayer.sendSystemMessage(Component.literal("Sent ")
                .append(Component.literal(secondsToTransfer + " seconds").withStyle(ChatFormatting.GREEN))
                .append(" of your time to " + targetPlayer.getGameProfile().name() + "."));

        targetPlayer.sendSystemMessage(Component.literal("Received ")
                .append(Component.literal(secondsToTransfer + " seconds").withStyle(ChatFormatting.GREEN))
                .append(" of time from " + sourcePlayer.getGameProfile().name() + "."));

        event.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
        event.setCanceled(true);
    }
}