package net.trivo.time.main.events;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;

import java.util.HashMap;
import java.util.Map;

@EventBusSubscriber(modid = "time", value = Dist.CLIENT)
public class ClientEvents {

    public static final Map<String, Long> CLIENT_SECONDS = new HashMap<>();
    public static final Map<String, Boolean> CLIENT_AFK = new HashMap<>();

    private static final float NAMETAG_SCALE = 0.025f;

    // ARGB colors
    private static final int COLOR_ACTIVE = 0xFF55FF55; // green
    private static final int COLOR_AFK = 0xFFAAAAAA;    // gray

    @SubscribeEvent
    public static void onRenderNameTag(RenderNameTagEvent.DoRender event) {
        // Safe check and cast to PlayerRenderState to ensure we read the raw profile name string
        if (!(event.getEntityRenderState() instanceof EntityRenderState playerState)) return;

        assert playerState.nameTag != null;
        String name = playerState.nameTag.getString();
        if (name == null || !CLIENT_SECONDS.containsKey(name)) return;

        long seconds = CLIENT_SECONDS.get(name);
        long hours = seconds / 3600;
        long minutes = (seconds % 3600) / 60;
        long secs = seconds % 60;

        String timeString = String.format("[%02d:%02d:%02d]", hours, minutes, secs);
        boolean afk = CLIENT_AFK.getOrDefault(name, false);
        int color = afk ? COLOR_AFK : COLOR_ACTIVE;

        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        float width = font.width(timeString);

        PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();

        // Fallback or use native attachment positions depending on availability
        double yOffset;
        if (playerState.nameTagAttachment != null) {
            yOffset = playerState.nameTagAttachment.y + 0.5;
        } else {
            yOffset = playerState.boundingBoxHeight + 0.25;
        }

        // Move up to head height BEFORE billboarding
        poseStack.translate(0.0, yOffset, 0.0);

        // Billboard to face the camera
        poseStack.mulPose(mc.gameRenderer.mainCamera().rotation());

        // Shrink to nametag-sized text
        poseStack.scale(NAMETAG_SCALE, -NAMETAG_SCALE, NAMETAG_SCALE);

        // One line below the nametag's own draw position
        event.getSubmitNodeCollector().submitText(
                poseStack,
                -width / 2.0f,
                10.0f,
                Component.literal(timeString).getVisualOrderText(),
                false,
                Font.DisplayMode.SEE_THROUGH,
                0xF000F0,
                color,
                0x40000000,
                0
        );

        poseStack.popPose();
    }
}