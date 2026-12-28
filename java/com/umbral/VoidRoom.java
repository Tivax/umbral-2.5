package com.umbral;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * A sealed black room built in empty sky. Everything needed to get the player home
 * is saved on the player, so a crash or a logout cannot strand them.
 */
public class VoidRoom {
    private static final String KEY = "umbralVoid";
    private static final int DOOR_Z = 34, END_Z = 36, DOOR_AT = 260, TIMEOUT = 700;

    public static boolean inside(ServerPlayer p) {
        return p.getPersistentData().contains(KEY);
    }

    public static boolean start(ServerPlayer p) {
        if (inside(p) || Grab.holds(p) || p.isCreative() || p.isSpectator()) return false;
        ServerLevel level = p.serverLevel();
        BlockPos origin = new BlockPos(p.getBlockX(), level.getMaxBuildHeight() - 10, p.getBlockZ());
        for (int i = 0; !empty(level, origin); i++) {
            if (i > 8) return false;
            origin = origin.offset(16, 0, 0);
        }
        for (int x = -4; x <= 4; x++) {
            for (int y = 0; y <= 6; y++) {
                for (int z = -1; z <= END_Z; z++) {
                    if (Math.abs(x) == 4 || y == 0 || y == 6 || z == -1 || z == END_Z) {
                        level.setBlock(origin.offset(x, y, z), UmbralMod.VOID_BLOCK.get().defaultBlockState(), 2);
                    }
                }
            }
        }
        CompoundTag t = new CompoundTag();
        t.putString("dim", level.dimension().location().toString());
        t.putDouble("x", p.getX());
        t.putDouble("y", p.getY());
        t.putDouble("z", p.getZ());
        t.putFloat("yaw", p.getYRot());
        t.putLong("origin", origin.asLong());
        t.putBoolean("trap", p.getRandom().nextBoolean());
        p.getPersistentData().put(KEY, t);
        p.stopRiding();
        p.teleportTo(level, origin.getX() + 0.5, origin.getY() + 1, origin.getZ() + 1.5, 0, 0);
        Net.send(p, Net.Fx.TEAR, 20);
        return true;
    }

    private static boolean empty(ServerLevel level, BlockPos origin) {
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-4, 0, -1), origin.offset(4, 6, END_Z))) {
            if (!level.isEmptyBlock(pos)) return false;
        }
        return true;
    }

    private static void door(ServerLevel level, BlockPos origin, BlockState state) {
        for (int x = -1; x <= 1; x++) {
            for (int y = 1; y <= 3; y++) level.setBlock(origin.offset(x, y, DOOR_Z), state, 2);
        }
    }

    private static void sound(ServerPlayer p, SoundEvent s) {
        Sounds.only(p, s, p.blockPosition(), 2f, 1f);
    }

    /** Sends the player home and removes the room. */
    private static void leave(ServerPlayer p) {
        CompoundTag t = p.getPersistentData().getCompound(KEY);
        ServerLevel level = p.server.getLevel(ResourceKey.create(Registries.DIMENSION,
                new ResourceLocation(t.getString("dim"))));
        if (level == null) level = p.server.overworld();
        BlockPos origin = BlockPos.of(t.getLong("origin"));
        p.getPersistentData().remove(KEY);
        p.teleportTo(level, t.getDouble("x"), t.getDouble("y"), t.getDouble("z"), t.getFloat("yaw"), 0);
        p.fallDistance = 0;
        Net.send(p, Net.Fx.VOIDSTATE, 0);
        clear(level, origin);
    }

    private static void clear(ServerLevel level, BlockPos origin) {
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-4, 0, -1), origin.offset(4, 6, END_Z))) {
            if (!level.isEmptyBlock(pos)) level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
        }
    }

    /** Back where they were, and it is waiting for them. */
    private static void die(ServerPlayer p) {
        leave(p);
        UmbralEntity shadow = UmbralMod.UMBRAL.get().create(p.serverLevel());
        if (shadow == null) return;
        shadow.moveTo(p.getX(), p.getY(), p.getZ(), 0, 0);
        p.serverLevel().addFreshEntity(shadow);
        Grab.start(shadow, p);
    }

    @SubscribeEvent
    public void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || !inside(p)) return;
        CompoundTag t = p.getPersistentData().getCompound(KEY);
        ServerLevel level = p.serverLevel();
        BlockPos origin = BlockPos.of(t.getLong("origin"));
        if (!p.isAlive()) {
            p.getPersistentData().remove(KEY);
            clear(level, origin);
            return;
        }
        if (p.tickCount % 10 == 0) Net.send(p, Net.Fx.VOIDSTATE, 20);
        int age = t.getInt("age") + 1;
        t.putInt("age", age);
        double x = p.getX() - origin.getX() - 0.5, z = p.getZ() - origin.getZ();
        // No pearling or teleporting out
        if (Math.abs(x) > 4 || z < -1 || z > END_Z + 1 || Math.abs(p.getY() - origin.getY() - 3) > 5) {
            p.teleportTo(level, origin.getX() + 0.5, origin.getY() + 1, origin.getZ() + 1.5, 0, 0);
            return;
        }
        String[] lines = {"I AM YOUR WORST NIGHTMARE", "NO ONE CAN HEAR YOU", "I WILL RIP YOU APART"};
        for (int i = 0; i < 3; i++) {
            if (age == 30 + i * 70) {
                sound(p, UmbralMod.VOID[i].get());
                Net.send(p, Net.Fx.TEXT, 50, lines[i]);
                Net.send(p, Net.Fx.SHAKE, 15);
            }
        }
        if (age == DOOR_AT) {
            door(level, origin, UmbralMod.WHITE_VOID.get().defaultBlockState());
            sound(p, UmbralMod.VOID[3].get());
            sound(p, UmbralMod.WOMAN.get());
        }
        if (age >= DOOR_AT) {
            if (age % 20 == 0) Net.send(p, Net.Fx.CORRUPT, 30);
            if (age % 30 == 0) sound(p, UmbralMod.WOMAN.get());
            boolean trap = t.getBoolean("trap");
            if (trap && z > DOOR_Z - 7) {
                door(level, origin, Blocks.AIR.defaultBlockState());
                die(p);
            } else if (!trap && z > DOOR_Z - 1.2 && Math.abs(x) < 2) {
                leave(p);
                Net.send(p, Net.Fx.TEAR, 12);
            } else if (age > TIMEOUT) {
                die(p);
            }
        }
    }

    @SubscribeEvent
    public void onBreak(BlockEvent.BreakEvent event) {
        if (event.getPlayer() instanceof ServerPlayer p && inside(p)) event.setCanceled(true);
    }

    /** Anyone who logged out inside is put back when they return. */
    @SubscribeEvent
    public void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && inside(p)) leave(p);
    }
}
