package net.trivo.time;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.trivo.time.main.events.ClientEvents;
import net.trivo.time.main.TimeSyncPayload;
import net.trivo.time.side.TimeGameRules;
import org.slf4j.Logger;
import com.mojang.logging.LogUtils;

import java.util.UUID;

@Mod(TimeMod.MODID)
public class TimeMod {

    public static final String MODID = "time";
    public static final Logger LOGGER = LogUtils.getLogger();

    public TimeMod(IEventBus modEventBus, ModContainer modContainer) {
        modEventBus.addListener(this::commonSetup);
        modEventBus.addListener(this::registerNetwork);

        TimeGameRules.register(modEventBus);
    }

    private void registerNetwork(RegisterPayloadHandlersEvent event) {
        event.registrar("time")
                .playToClient(
                        TimeSyncPayload.TYPE,
                        TimeSyncPayload.STREAM_CODEC,
                        (payload, context) -> {
                            context.enqueueWork(() -> {
                                net.minecraft.client.multiplayer.ClientLevel level = net.minecraft.client.Minecraft.getInstance().level;
                                if (level != null) {
                                    net.minecraft.world.entity.player.Player player = level.getPlayerByUUID(payload.playerUuid());
                                    if (player != null) {
                                        // Use standard string keys safely
                                        String username = player.getGameProfile().name();
                                        ClientEvents.CLIENT_SECONDS.put(username, payload.secondsLeft());
                                        ClientEvents.CLIENT_AFK.put(username, payload.isAfk());
                                    }
                                }
                            });
                        }
                );
    }

    private void commonSetup(FMLCommonSetupEvent event) {}
}