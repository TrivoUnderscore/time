package net.trivo.time.side;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.serialization.Codec;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.level.gamerules.GameRule;
import net.minecraft.world.level.gamerules.GameRuleCategory;
import net.minecraft.world.level.gamerules.GameRuleType;
import net.minecraft.world.level.gamerules.GameRuleTypeVisitor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

public class TimeGameRules {

    private static final DeferredRegister<GameRule<?>> GAMERULES =
            DeferredRegister.create(BuiltInRegistries.GAME_RULE, "time");

    public static final Supplier<GameRule<Integer>> HOURS_TO_GIVE = GAMERULES.register(
            "hours_to_give", () -> new GameRule<>(
                    GameRuleCategory.MISC, GameRuleType.INT, IntegerArgumentType.integer(1, 720),
                    GameRuleTypeVisitor::visitInteger, Codec.intRange(1, 720), i -> i, 2, FeatureFlagSet.of()
            )
    );

    public static final Supplier<GameRule<Integer>> UTC_BASE_HOUR = GAMERULES.register(
            "utc_base_hour", () -> new GameRule<>(
                    GameRuleCategory.MISC, GameRuleType.INT, IntegerArgumentType.integer(-12, 14),
                    GameRuleTypeVisitor::visitInteger, Codec.intRange(-12, 14), i -> i, 0, FeatureFlagSet.of()
            )
    );

    public static final Supplier<GameRule<Integer>> RENEW_INTERVAL = GAMERULES.register(
            "hours_renew_interval", () -> new GameRule<>(
                    GameRuleCategory.MISC, GameRuleType.INT, IntegerArgumentType.integer(1, 720),
                    GameRuleTypeVisitor::visitInteger, Codec.intRange(1, 720), i -> i, 24, FeatureFlagSet.of()
            )
    );

    public static final Supplier<GameRule<Boolean>> TIME_STEAL = GAMERULES.register(
            "time_steal", () -> new GameRule<>(
                    GameRuleCategory.PLAYER, GameRuleType.BOOL, BoolArgumentType.bool(),
                    GameRuleTypeVisitor::visitBoolean, Codec.BOOL, b -> b ? 1 : 0, false, FeatureFlagSet.of()
            )
    );

    public static void register(IEventBus modEventBus) {
        GAMERULES.register(modEventBus);
    }
}