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
    private static final float NAMETAG_SCALE = 0.025f;
    private static final int COLOR_ACTIVE = 0xFF55FF55; // Clean Green

    @SubscribeEvent
    public static void onRenderNameTag(RenderNameTagEvent.DoRender event) {
        EntityRenderState playerState = event.getEntityRenderState();

        if (playerState.nameTag == null) return;
        String name = playerState.nameTag.getString();
        if (!CLIENT_SECONDS.containsKey(name)) return;

        long seconds = CLIENT_SECONDS.get(name);
        long hours = seconds / 3600;
        long minutes = (seconds % 3600) / 60;
        long secs = seconds % 60;

        String timeString = String.format("[%02d:%02d:%02d]", hours, minutes, secs);

        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        float width = font.width(timeString);

        PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();

        double yOffset = (playerState.nameTagAttachment != null)
                ? playerState.nameTagAttachment.y + 0.5
                : playerState.boundingBoxHeight + 0.25;

        poseStack.translate(0.0, yOffset, 0.0);
        poseStack.mulPose(mc.gameRenderer.getMainCamera().rotation());
        poseStack.scale(NAMETAG_SCALE, -NAMETAG_SCALE, NAMETAG_SCALE);

        event.getSubmitNodeCollector().submitText(
                poseStack,
                -width / 2.0f,
                10.0f,
                Component.literal(timeString).getVisualOrderText(),
                false,
                Font.DisplayMode.SEE_THROUGH,
                0xF000F0,
                COLOR_ACTIVE,
                0x40000000,
                0
        );

        poseStack.popPose();
    }
}