package com.umbral;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.AbstractGlassBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/** Things that happen to you at home. At most one a minute. */
public class House {
    @SubscribeEvent
    public void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && p.serverLevel() == p.server.overworld()) {
            Corruption.get(p.server).place(event.getPos());
        }
    }

    @SubscribeEvent
    public void onBreak(BlockEvent.BreakEvent event) {
        if (event.getPlayer() instanceof ServerPlayer p && p.serverLevel() == p.server.overworld()) {
            Corruption.get(p.server).unplace(event.getPos());
        }
    }

    @SubscribeEvent
    public void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        if (p.tickCount % 1200 != 0 || p.isCreative() || p.isSpectator() || VoidRoom.inside(p) || Grab.holds(p)) return;
        if (p.getRandom().nextInt(10) < 7) run(p);
    }

    /** Returns false if the player is not indoors. */
    public static boolean run(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        if (level != p.server.overworld() || level.canSeeSky(p.blockPosition().above())) return false;
        List<BlockPos> mine = Corruption.get(p.server).placedNear(p.blockPosition(), 12);
        if (mine.size() < 8) return false; // a cave is not a house
        RandomSource r = p.getRandom();
        int roll = r.nextInt(100);
        if (roll < 12) tamper(level, mine, r);
        else if (roll < 45) knock(level, p);
        else if (roll < 80) peer(level, p);
        else Sounds.only(p, UmbralMod.STEPS.get(), p.blockPosition().above(3), 1.3f, 0.8f);
        return true;
    }

    private static boolean glass(BlockState s) {
        return s.getBlock() instanceof AbstractGlassBlock || s.getBlock() instanceof IronBarsBlock;
    }

    private static BlockPos find(ServerLevel level, ServerPlayer p, boolean window) {
        BlockPos best = null;
        for (BlockPos pos : BlockPos.betweenClosed(p.blockPosition().offset(-10, -1, -10),
                p.blockPosition().offset(10, 3, 10))) {
            BlockState s = level.getBlockState(pos);
            if (window ? glass(s) : s.getBlock() instanceof DoorBlock || glass(s)) {
                if (best == null || p.getRandom().nextInt(4) == 0) best = pos.immutable();
            }
        }
        return best;
    }

    private static void knock(ServerLevel level, ServerPlayer p) {
        BlockPos at = find(level, p, false);
        if (at == null) return;
        level.playSound(null, at, glass(level.getBlockState(at)) ? UmbralMod.KNOCK_GLASS.get()
                : UmbralMod.KNOCK_WOOD.get(), SoundSource.HOSTILE, 1.5f, 1f);
    }

    /** It stands outside a window and looks in. */
    private static void peer(ServerLevel level, ServerPlayer p) {
        BlockPos window = find(level, p, true);
        if (window == null) return;
        Vec3 away = Vec3.atCenterOf(window).subtract(p.position());
        Direction out = Direction.getNearest(away.x, 0, away.z);
        BlockPos spot = window.relative(out);
        for (int i = 0; i < 4 && level.isEmptyBlock(spot.below()); i++) spot = spot.below();
        if (!level.isEmptyBlock(spot) && !level.isEmptyBlock(spot.above())) return;
        UmbralEntity e = UmbralMod.UMBRAL.get().create(level);
        if (e == null) return;
        e.moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, out.getOpposite().toYRot(), 0);
        e.begin(UmbralState.PEERING, p);
        level.addFreshEntity(e);
    }

    /** Breaks (dropping the item) or nudges something nobody is looking at. Never containers. */
    private static void tamper(ServerLevel level, List<BlockPos> mine, RandomSource r) {
        if (!UmbralMod.BLOCK_DAMAGE.get()) return;
        for (int i = 0; i < 20; i++) {
            BlockPos pos = mine.get(r.nextInt(mine.size()));
            BlockState s = level.getBlockState(pos);
            // Loose objects only: not walls, floors, doors, beds or anything holding items
            if (s.isAir() || s.hasBlockEntity() || s.isSolidRender(level, pos) && !s.is(net.minecraft.world.level.block.Blocks.CRAFTING_TABLE)
                    || s.getBlock() instanceof DoorBlock || glass(s)
                    || s.hasProperty(BlockStateProperties.BED_PART)
                    || s.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) || watched(level, pos)) continue;
            BlockPos to = pos.relative(Direction.Plane.HORIZONTAL.getRandomDirection(r));
            if (r.nextBoolean() && level.isEmptyBlock(to) && s.canSurvive(level, to) && !watched(level, to)) {
                level.removeBlock(pos, false);
                level.setBlock(to, s, 3);
                Corruption c = Corruption.get(level.getServer());
                c.unplace(pos);
                c.place(to);
            } else {
                level.destroyBlock(pos, true);
                Corruption.get(level.getServer()).unplace(pos);
            }
            return;
        }
    }

    private static boolean watched(ServerLevel level, BlockPos pos) {
        for (Player p : level.players()) {
            Vec3 to = Vec3.atCenterOf(pos).subtract(p.getEyePosition());
            if (to.lengthSqr() < 1024 && p.getViewVector(1f).dot(to.normalize()) > 0.3) return true;
        }
        return false;
    }
}
