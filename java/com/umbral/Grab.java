package com.umbral;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/** The death scene: it lifts the victim to its face, in the world, where everyone can watch. */
public class Grab {
    private static final int LENGTH = 60;

    private static final class Scene {
        UmbralEntity shadow;
        Vec3 start, forward;
        float yaw;
        int age;
        boolean finishing;
    }

    private static final Map<UUID, Scene> SCENES = new HashMap<>();

    public static boolean holds(ServerPlayer p) {
        return SCENES.containsKey(p.getUUID());
    }

    public static void start(UmbralEntity shadow, ServerPlayer p) {
        if (holds(p) || p.isCreative() || p.isSpectator()) return;
        p.stopRiding();
        Scene s = new Scene();
        s.shadow = shadow;
        s.start = p.position();
        s.yaw = p.getYRot();
        s.forward = Vec3.directionFromRotation(0, s.yaw);
        SCENES.put(p.getUUID(), s);
        shadow.grab(p);
        place(s, p);
        Net.send(p, Net.Fx.JUMPSCARE, LENGTH, Integer.toString(shadow.getId()));
        p.level().playSound(null, p.blockPosition(), UmbralMod.JUMPSCARE.get(), SoundSource.HOSTILE, 3f, 1f);
    }

    private static void place(Scene s, ServerPlayer p) {
        double pull = Math.min(1.0, s.age / (LENGTH - 10.0));
        Vec3 at = s.start.add(0, 1.7 * Math.min(1.0, s.age / 20.0), 0);
        p.connection.teleport(at.x, at.y, at.z, s.yaw, 0);
        Vec3 face = at.add(s.forward.scale(2.4 - 1.5 * pull));
        float back = s.yaw + 180;
        s.shadow.moveTo(face.x, s.start.y, face.z, back, 0);
        s.shadow.setYHeadRot(back);
        s.shadow.setYBodyRot(back);
    }

    @SubscribeEvent
    public void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        Scene s = SCENES.get(p.getUUID());
        if (s == null) return;
        if (!p.isAlive() || s.shadow.isRemoved()) {
            SCENES.remove(p.getUUID());
            s.shadow.discard();
            return;
        }
        place(s, p);
        if (s.age % 20 == 10) {
            p.level().playSound(null, p.blockPosition(), UmbralMod.GROWL.get(), SoundSource.HOSTILE, 3f, 1f);
        }
        if (++s.age >= LENGTH) {
            s.finishing = true;
            p.hurt(s.shadow.shadowDamage(), 100000f); // totems still work
            SCENES.remove(p.getUUID());
            s.shadow.discard();
        }
    }

    /** Nothing else can hurt a held player. */
    @SubscribeEvent
    public void onAttack(LivingAttackEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            Scene s = SCENES.get(p.getUUID());
            if (s != null && !s.finishing) event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        Scene s = SCENES.remove(event.getEntity().getUUID());
        if (s != null) s.shadow.discard();
    }
}
