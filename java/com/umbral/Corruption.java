package com.umbral;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;

/** Days, explored chunks and player-placed blocks, saved with the world. */
public class Corruption extends SavedData {
    private static final int SAFE = 15;
    private long ticks;
    private final List<Long> explored = new ArrayList<>(), pending = new ArrayList<>();
    private final Set<Long> exploredSet = new HashSet<>();
    private final Map<Long, Set<Long>> placed = new HashMap<>();
    private final List<int[]> clouds = new ArrayList<>(); // x, y, z, ticks left

    public static Corruption get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(Corruption::load, Corruption::new,
                "umbral_corruption");
    }

    private static Corruption load(CompoundTag tag) {
        Corruption c = new Corruption();
        c.ticks = tag.getLong("ticks");
        for (long chunk : tag.getLongArray("explored")) c.explore(chunk);
        for (long chunk : tag.getLongArray("pending")) c.pending.add(chunk);
        for (long pos : tag.getLongArray("placed")) c.place(BlockPos.of(pos));
        return c;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putLong("ticks", ticks);
        tag.putLongArray("explored", explored);
        tag.putLongArray("pending", pending);
        tag.putLongArray("placed", placed.values().stream().flatMap(Set::stream).mapToLong(Long::longValue).toArray());
        return tag;
    }

    private void explore(long chunk) {
        if (exploredSet.add(chunk)) explored.add(chunk);
    }

    public void place(BlockPos pos) {
        placed.computeIfAbsent(ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4), k -> new HashSet<>())
                .add(pos.asLong());
        setDirty();
    }

    public void unplace(BlockPos pos) {
        Set<Long> set = placed.get(ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4));
        if (set != null && set.remove(pos.asLong())) setDirty();
    }

    /** Player-placed blocks within this distance. */
    public List<BlockPos> placedNear(BlockPos pos, int radius) {
        List<BlockPos> found = new ArrayList<>();
        int cx = pos.getX() >> 4, cz = pos.getZ() >> 4;
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                for (long l : placed.getOrDefault(ChunkPos.asLong(cx + x, cz + z), Set.of())) {
                    BlockPos p = BlockPos.of(l);
                    if (p.distSqr(pos) <= radius * radius) found.add(p);
                }
            }
        }
        return found;
    }

    public int day() {
        return (int) (ticks / 24000) + 1;
    }

    public int stage() {
        int d = day();
        return d >= 30 ? 5 : d >= 25 ? 4 : d >= 15 ? 3 : d >= 8 ? 2 : d >= 4 ? 1 : 0;
    }

    public void setDay(int day) {
        ticks = (day - 1) * 24000L;
        setDirty();
    }

    public void tick(MinecraftServer server) {
        if (server.getPlayerList().getPlayers().isEmpty()) return;
        ticks++;
        setDirty();
        int stage = stage();
        ServerLevel over = server.overworld();
        long time = over.getDayTime(), inDay = time % 24000;
        if (stage == 3 && inDay > 13000 && inDay < 23000 && ticks % 2 == 0) over.setDayTime(time - 1);
        if (stage >= 4 && inDay > 1000 && inDay < 12000) over.setDayTime(time - inDay + 13000);

        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (ticks % 40 == 0) Net.send(p, Net.Fx.STAGE, stage);
            if (ticks % 100 == 0 && p.serverLevel() == over) {
                ChunkPos c = p.chunkPosition();
                for (int x = -3; x <= 3; x++) {
                    for (int z = -3; z <= 3; z++) explore(ChunkPos.asLong(c.x + x, c.z + z));
                }
            }
            if (p.isCreative() || p.isSpectator() || VoidRoom.inside(p) || Grab.holds(p)) continue;
            if (ticks % 20 == 0 && p.getRandom().nextInt(new int[]{520, 380, 260, 150, 75, 30}[stage]) == 0) {
                ambient(p, stage);
            }
        }

        RandomSource r = over.getRandom();
        // A new patch somewhere explored, every 3 minutes at first and every 20 seconds from day 30
        if (ticks % (new int[]{180, 120, 90, 60, 40, 20}[stage] * 20) == 0 && !explored.isEmpty()
                && pending.size() < 500) {
            pending.add(explored.get(r.nextInt(explored.size())));
        }
        if (ticks % 20 == 0 && UmbralMod.BLOCK_DAMAGE.get()) {
            for (int i = pending.size() - 1; i >= 0; i--) {
                ChunkPos c = new ChunkPos(pending.get(i));
                if (!over.hasChunk(c.x, c.z)) continue; // waits until someone loads it
                pending.remove(i);
                patch(over, c);
                break;
            }
        }
        clouds(server, over, stage);
    }

    private void patch(ServerLevel level, ChunkPos chunk) {
        RandomSource r = level.getRandom();
        BlockPos column = new BlockPos(chunk.getMinBlockX() + r.nextInt(16), 0, chunk.getMinBlockZ() + r.nextInt(16));
        int size = 1 + r.nextInt(3);
        for (int x = -size; x <= size; x++) {
            for (int z = -size; z <= size; z++) {
                if (x * x + z * z > size * size + r.nextInt(2)) continue;
                BlockPos c = column.offset(x, 0, z);
                if (!level.hasChunk(c.getX() >> 4, c.getZ() >> 4)) continue;
                BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, c).below();
                BlockState s = level.getBlockState(top);
                // Natural blocks only, and never near anything a player has placed
                boolean natural = s.is(BlockTags.DIRT) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.SAND)
                        || s.is(Blocks.GRAVEL) || s.is(Blocks.SNOW_BLOCK)
                        || (s.getBlock() instanceof LeavesBlock && !s.getValue(LeavesBlock.PERSISTENT));
                if (natural && placedNear(top, SAFE).isEmpty()) {
                    level.setBlock(top, UmbralMod.VOID_BLOCK.get().defaultBlockState(), 3);
                }
            }
        }
    }

    /** Short-lived banks of black cloud. */
    private void clouds(MinecraftServer server, ServerLevel level, int stage) {
        RandomSource r = level.getRandom();
        if (stage >= 1 && ticks % 200 == 0 && r.nextInt(14 - stage * 2) == 0) {
            List<ServerPlayer> players = level.players();
            if (!players.isEmpty()) {
                BlockPos at = players.get(r.nextInt(players.size())).blockPosition()
                        .offset(r.nextInt(97) - 48, 0, r.nextInt(97) - 48);
                if (level.hasChunk(at.getX() >> 4, at.getZ() >> 4)) {
                    BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, at);
                    clouds.add(new int[]{top.getX(), top.getY(), top.getZ(), 300 + r.nextInt(400)});
                }
            }
        }
        clouds.removeIf(c -> --c[3] <= 0);
        if (ticks % 5 != 0) return;
        for (int[] c : clouds) {
            for (ServerPlayer p : level.players()) {
                level.sendParticles(p, ParticleTypes.SQUID_INK, true, c[0], c[1] + 2, c[2], 50, 2.5, 1.2, 2.5, 0.005);
                if (p.distanceToSqr(c[0], c[1] + 1, c[2]) < 16) {
                    p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 60, 0, false, false));
                }
            }
        }
    }

    private void ambient(ServerPlayer p, int stage) {
        RandomSource r = p.getRandom();
        BlockPos near = p.blockPosition().offset(r.nextInt(17) - 8, 0, r.nextInt(17) - 8);
        if (stage >= 2 && r.nextInt(25) == 0) {
            VoidRoom.start(p);
            return;
        }
        int roll = r.nextInt(100);
        if (roll < 18) Sounds.only(p, UmbralMod.STEPS.get(), near, 1.2f, 0.9f + r.nextFloat() * 0.2f);
        else if (roll < 28) Sounds.only(p, UmbralMod.TWIG.get(), near, 1.2f, 0.8f + r.nextFloat() * 0.4f);
        else if (roll < 38) Sounds.only(p, UmbralMod.RUSTLE.get(), near, 1.2f, 0.9f);
        else if (roll < 48) Sounds.only(p, UmbralMod.WHISPER.get(), near, 0.8f, 1f);
        else if (roll < 62) Scary.voice(p);
        else if (stage == 0) return;
        else if (roll < 68) Sounds.only(p, UmbralMod.GROWL.get(), near, 2f, 1f);
        else if (roll < 74) Sounds.only(p, UmbralMod.WOMAN.get(), p.blockPosition().offset(24, 0, -18), 3f, 1f);
        else if (roll < 82) Nightmare.random(p);
        else if (roll < 87) Net.send(p, Net.Fx.PEEK, 45);
        else if (roll < 92) Net.send(p, Net.Fx.HANDS, 100);
        else if (roll < 96) Net.send(p, Net.Fx.TEAR, 6);
        else Scary.chat(p, stage);
    }
}
