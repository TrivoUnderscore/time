package net.trivo.time;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.slf4j.Logger;
import com.mojang.logging.LogUtils;

@Mod(TimeMod.MODID)
public class TimeMod {

    public static final String MODID = "time";
    public static final Logger LOGGER = LogUtils.getLogger();

    public TimeMod(IEventBus modEventBus, ModContainer modContainer) {
        modEventBus.addListener(this::commonSetup);

        // FIX: Register the network payload directly to the mod event bus
        modEventBus.addListener(this::registerNetwork);

        TimeGameRules.register(modEventBus);
    }

    // FIX: Removed "static" and "@SubscribeEvent" since we pass it via direct method reference now
    private void registerNetwork(RegisterPayloadHandlersEvent event) {
        event.registrar("time")
                .playToClient(
                        TimeSyncPayload.TYPE,
                        TimeSyncPayload.STREAM_CODEC,
                        (payload, context) -> {
                            context.enqueueWork(() -> {
                                TickEvents.CLIENT_SECONDS.put(payload.playerUuid(), payload.secondsLeft());
                                TickEvents.CLIENT_AFK.put(payload.playerUuid(), payload.isAfk());
                            });
                        }
                );
    }

    private void commonSetup(FMLCommonSetupEvent event) {}
}