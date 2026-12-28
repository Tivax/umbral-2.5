package com.umbral;

import net.minecraft.server.level.ServerPlayer;

/** Long events that play out on one player's screen. */
public final class Nightmare {
    public static final Net.Fx[] LONG = {Net.Fx.DROWN, Net.Fx.BLEED, Net.Fx.WARP, Net.Fx.WATCHERS, Net.Fx.DRAG};

    public static void start(ServerPlayer p, Net.Fx fx) {
        Net.send(p, fx, fx == Net.Fx.DRAG ? 60 : 240);
        Sounds.only(p, UmbralMod.NIGHTMARE.get(), p.blockPosition(), 2f, 1f);
        Sounds.only(p, UmbralMod.GROWL.get(), p.blockPosition(), 2f, 1f);
        Net.send(p, Net.Fx.SHAKE, 20);
        Net.send(p, Net.Fx.CORRUPT, 12);
    }

    public static void random(ServerPlayer p) {
        start(p, LONG[p.getRandom().nextInt(LONG.length)]);
    }
}
