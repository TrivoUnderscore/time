package net.trivo.time;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.util.TriState;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;

import java.util.UUID;

@EventBusSubscriber(modid = "time", value = Dist.CLIENT)
public class ClientRendererEvents {

    @SubscribeEvent
    public static void onRenderNameTag(RenderNameTagEvent.CanRender event) {
        if (!(event.getEntity() instanceof Player targetPlayer)) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.getCameraEntity() == null) return;

        UUID uuid = targetPlayer.getUUID();
        long totalSeconds = TickEvents.CLIENT_SECONDS.getOrDefault(uuid, 0L);
        boolean isAfk = TickEvents.CLIENT_AFK.getOrDefault(uuid, false);

        if (isAfk) {
            Vec3 cameraPos = mc.getCameraEntity().getEyePosition(1.0F);
            Vec3 targetPos = targetPlayer.getEyePosition(1.0F);

            HitResult raycast = mc.level.clip(new ClipContext(
                    cameraPos,
                    targetPos,
                    ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE,
                    mc.getCameraEntity()
            ));

            if (raycast.getType() == HitResult.Type.BLOCK) {
                event.setCanRender(TriState.FALSE);
                return;
            }
        }

        long hours = totalSeconds / 3600;
        long mins = (totalSeconds % 3600) / 60;
        long secs = totalSeconds % 60;
        String balanceDisplay = String.format("[%02dh %02dm %02ds]", hours, mins, secs);

        Component currentName = event.getContent();
        if (currentName == null) {
            currentName = Component.empty();
        }

        Component updatedTag = Component.empty()
                .append(Component.literal(balanceDisplay + " ").withStyle(isAfk ? ChatFormatting.GRAY : ChatFormatting.GREEN))
                .append(currentName);

        event.setContent(updatedTag);
    }
}