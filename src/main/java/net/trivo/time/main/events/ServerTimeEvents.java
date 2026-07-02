package net.trivo.time.main.events;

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

    // FIX: Listen to EntityInteractSpecific to gain access to the precise local click positions
    @SubscribeEvent
    public static void onPlayerRightClickPlayer(PlayerInteractEvent.EntityInteractSpecific event) {
        // Only process authority logic on the logical server side
        if (event.getLevel().isClientSide()) return;

        // ISSUE FIX 1: Only execute on the main hand to prevent double transactions
        if (event.getHand() != InteractionHand.MAIN_HAND) return;

        // Ensure both participants are actual server players
        if (!(event.getEntity() instanceof ServerPlayer sourcePlayer)) return;
        if (!(event.getTarget() instanceof ServerPlayer targetPlayer)) return;

        // Prevent self-interaction loops
        if (sourcePlayer.getUUID().equals(targetPlayer.getUUID())) return;

        // FIX: Grab the local relative position vector directly from the event
        Vec3 localPos = event.getLocalPos();
        if (localPos == null) return;

        // As per the NeoForge documentation provided:
        // localPos.y ranges strictly from 0 (feet) to the target entity's height.
        // We calculate eye height offset dynamically using the target player
        double eyeHeightOffset = targetPlayer.getEyeHeight();

        // If they click lower than just below eye level (e.g., body/legs), ignore it
        if (localPos.y() < eyeHeightOffset - 0.2) {
            return;
        }

        TimeSavedData data = TimeSavedData.get(sourcePlayer.level().getServer());
        UUID sourceUuid = sourcePlayer.getUUID();
        UUID targetUuid = targetPlayer.getUUID();

        // Convert current live ticks to remaining seconds
        long sourceLiveTicks = data.getLiveTicks(sourceUuid);
        long sourceSeconds = sourceLiveTicks / 20;

        // If the player doesn't have any complete or partial time to give
        if (sourceLiveTicks <= 0 || sourceSeconds <= 0) {
            sourcePlayer.sendSystemMessage(Component.literal("§cYou have no time left to give!"));
            return;
        }

        // Transfer up to 1 minute (60s), or remaining partial second values if under 60
        long secondsToTransfer = Math.min(60, sourceSeconds);
        long ticksToTransfer = secondsToTransfer * 20;

        // Update balances instantly on backend data storage
        data.setLiveTicks(sourceUuid, sourceLiveTicks - ticksToTransfer);
        data.setLiveTicks(targetUuid, data.getLiveTicks(targetUuid) + ticksToTransfer);

        // Send notifications
        sourcePlayer.sendSystemMessage(Component.literal(
                String.format("§aSent %d seconds of your time to %s!", secondsToTransfer, targetPlayer.getGameProfile().name())
        ));
        targetPlayer.sendSystemMessage(Component.literal(
                String.format("§aReceived %d seconds of time from %s!", secondsToTransfer, sourcePlayer.getGameProfile().name())
        ));

        // Mark the action complete to play standard hand-swing feedback animations
        event.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
        event.setCanceled(true);
    }
}