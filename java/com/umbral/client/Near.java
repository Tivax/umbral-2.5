package com.umbral.client;

import com.umbral.ClientConfig;
import com.umbral.UmbralEntity;
import com.umbral.UmbralMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;

/** Blur, warping and a rising shriek as the Umbral gets close. */
final class Near {
    static float closeness;
    private static int level;
    private static Shriek shriek;

    static void tick() {
        var mc = Minecraft.getInstance();
        closeness = 0;
        if (mc.level != null && mc.player != null) {
            for (var e : mc.level.entitiesForRendering()) {
                // Seen through a window it looks calm and clear
                if (e instanceof UmbralEntity u && !u.isInvisible() && !u.isPeering()) {
                    closeness = Math.max(closeness, 1f - mc.player.distanceTo(u) / 28f);
                }
            }
        }
        if (closeness > 0 && (shriek == null || shriek.isStopped())) {
            shriek = new Shriek();
            mc.getSoundManager().play(shriek);
        }
        int want = closeness > 0.75f ? 3 : closeness > 0.5f ? 2 : closeness > 0.25f ? 1 : 0;
        // Long events distort the screen too
        if (ClientFx.warp > 0 || ClientFx.drown > 0) want = Math.max(want, 2);
        if (ClientFx.corrupt > 0) want = 3;
        else if (ClientFx.inVoid > 0) want = Math.max(want, 2);
        if (ClientFx.inVoid > 0 && (voidLoop == null || voidLoop.isStopped())) {
            voidLoop = new VoidGrowl();
            mc.getSoundManager().play(voidLoop);
        }
        if (!ClientConfig.FLASHING.get() || mc.level == null) want = 0;
        if (want != level || (want > 0 && mc.gameRenderer.currentEffect() == null)) {
            level = want;
            if (want == 0) mc.gameRenderer.shutdownEffect();
            else mc.gameRenderer.loadEffect(new ResourceLocation(UmbralMod.ID, "shaders/post/near" + want + ".json"));
        }
    }

    private static VoidGrowl voidLoop;

    private static final class VoidGrowl extends AbstractTickableSoundInstance {
        VoidGrowl() {
            super(UmbralMod.VOID_GROWL.get(), SoundSource.HOSTILE, SoundInstance.createUnseededRandom());
            looping = true;
            relative = true;
            attenuation = Attenuation.NONE;
            volume = 0.8f;
        }

        @Override
        public void tick() {
            if (Minecraft.getInstance().level == null || ClientFx.inVoid <= 0) stop();
        }
    }

    private static final class Shriek extends AbstractTickableSoundInstance {
        Shriek() {
            super(UmbralMod.SHRIEK.get(), SoundSource.HOSTILE, SoundInstance.createUnseededRandom());
            looping = true;
            relative = true;
            attenuation = Attenuation.NONE;
            volume = 0.01f;
        }

        @Override
        public void tick() {
            if (Minecraft.getInstance().level == null || closeness <= 0) {
                stop();
                return;
            }
            volume = 0.01f + closeness * closeness * 0.7f;
            pitch = 0.8f + closeness * 0.35f;
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }
    }
}
