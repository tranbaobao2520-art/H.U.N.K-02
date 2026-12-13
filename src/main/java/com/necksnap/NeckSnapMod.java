package com.necksnap;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.*;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import java.util.Locale;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod(NeckSnapMod.ID)
public class NeckSnapMod {
    public static final String ID = "necksnap";
    // moves
    public static final int RELEASE = 0, CHOKE = 1, SNAP = 2, KNIFE = 3; // KNIFE + 0..3
    public static final int KNIFE_VARIANTS = 4;
    public static final int GRAB_TICKS = 9, PLAYER_HOLD_LIMIT = 200;
    private static final int[] LENGTH = {0, 0, 26, 36, 32, 34, 42};
    public static final int[][] STRIKES = {{}, {}, {7}, {7, 12, 19}, {11}, {9, 19}, {13, 25}};

    // sound timing: blade going in / blade dragged out
    private static final int[][] STABS = {{}, {}, {7}, {7, 12, 19}, {11}, {9}, {13}};
    private static final int[][] CUTS = {{}, {}, {}, {23}, {18}, {17}, {22}};
    public static boolean isStab(int move, int tick) { return has(STABS[move], tick); }
    public static boolean isCut(int move, int tick) { return has(CUTS[move], tick); }
    private static boolean has(int[] ticks, int tick) {
        for (int t : ticks) if (t == tick) return true;
        return false;
    }

    public static int length(int move) { return LENGTH[move]; }
    public static boolean fromFront(int move) { return move == KNIFE || move == KNIFE + 2; }
    public static boolean isStrike(int move, int tick) {
        for (int s : STRIKES[move]) if (s == tick) return true;
        return false;
    }
    /** Any item whose id or (renamed) name contains "dagger". */
    public static boolean isDagger(ItemStack stack) {
        if (stack.isEmpty()) return false;
        return ForgeRegistries.ITEMS.getKey(stack.getItem()).getPath().contains("dagger")
                || stack.getHoverName().getString().toLowerCase(Locale.ROOT).contains("dagger");
    }

    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ID);
    public static final RegistryObject<Item> DAGGER = ITEMS.register("dagger",
            () -> new SwordItem(Tiers.IRON, 2, -1.8F, new Item.Properties()));
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, ID);
    public static final RegistryObject<SoundEvent> SNAP_SOUND = SOUNDS.register("snap",
            () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(ID, "snap")));
    public static final RegistryObject<SoundEvent> SLIT_SOUND = SOUNDS.register("slit",
            () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(ID, "slit")));
    public static final RegistryObject<SoundEvent> STAB_SOUND = SOUNDS.register("stab",
            () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(ID, "stab")));

    public NeckSnapMod() {
        var bus = FMLJavaModLoadingContext.get().getModEventBus();
        SOUNDS.register(bus);
        ITEMS.register(bus);
        bus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.COMBAT) e.accept(DAGGER.get());
        });
        Net.register();
        MinecraftForge.EVENT_BUS.register(Takedown.class);
    }
}
