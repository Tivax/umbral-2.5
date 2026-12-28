package com.umbral.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.umbral.UmbralEntity;
import com.umbral.UmbralMod;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/** A round, gaunt 3D monster built from tapered limbs, about four blocks tall. */
public class UmbralRenderer extends EntityRenderer<UmbralEntity> {
    private static final ResourceLocation FLAT =
            new ResourceLocation(UmbralMod.ID, "textures/entity/flat.png");
    private static final int SKIN = 0x0E0A10, MAW = 0x3A0206, BONE = 0x8A7F70, SIDES = 10;

    public UmbralRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public void render(UmbralEntity e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        if (e.isInvisible()) return;
        float t = e.tickCount + partial;
        boolean grab = e.isGrabbing();
        int mode = e.pose();
        float walk = e.walkAnimation.position(partial), speed = Math.min(1f, e.walkAnimation.speed(partial));
        pose.pushPose();
        pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180 - Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot)));
        pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180)); // local +Z is forward
        inflate = 0;
        alpha = 255;
        body(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(FLAT)), t, grab, mode, walk, speed, light);
        // Two faint, breathing shells soften the edges into shadow
        for (int i = 1; i <= 2; i++) {
            inflate = i * 0.045 + Math.sin(t * 0.2 + i * 2) * 0.012;
            alpha = i == 1 ? 80 : 40;
            body(pose, buffers.getBuffer(RenderType.entityTranslucent(FLAT)), t, grab, mode, walk, speed, light);
        }
        pose.popPose();
        super.render(e, yaw, partial, pose, buffers, light);
    }

    private static double inflate;
    private static int alpha;

    private void body(PoseStack pose, VertexConsumer v, float t, boolean grab, int mode, float walk, float speed,
                      int light) {
        double breathe = Math.sin(t * 0.12) * 0.05;
        boolean climb = mode == UmbralEntity.CLIMB;
        double run = Math.max(0, speed - 0.4) / 0.6;
        pose.pushPose();
        // Leans into a run and into the wall when climbing
        pose.translate(0, 1.65, 0);
        pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees((float) (climb ? 12 : run * 38)));
        pose.translate(0, -1.65, 0);

        // Legs, hunched spine and ribs
        for (int s = -1; s <= 1; s += 2) {
            double step = climb ? Math.sin(t * .5 + s * 1.57) : Math.sin(walk * .9 + (s > 0 ? 0 : Math.PI)) * speed;
            double lift = Math.max(0, step) * (climb ? .5 : .35);
            Vec3 knee = p(s * .42, .95 + lift, .2 + step * .35);
            tube(pose, v, p(s * .22, 1.7, 0), knee, .14, .09, SKIN, light);
            tube(pose, v, knee, p(s * .3, lift, -.05 + step * .6), .09, .03, SKIN, light);
        }
        Vec3 hip = p(0, 1.65, 0), chest = p(0, 2.75 + breathe, -.12), neck = p(0, 3.2, .12);
        tube(pose, v, hip, chest, .17, .36, SKIN, light);
        tube(pose, v, chest, neck, .36, .09, SKIN, light);
        for (int i = 0; i < 4; i++) {
            double y = 2.0 + i * .2;
            for (int s = -1; s <= 1; s += 2) {
                tube(pose, v, p(0, y, -.2), p(s * (.2 + i * .04), y - .08, .2), .035, .012, SKIN, light);
            }
        }
        // Long arms with claws; they reach out when it grabs
        for (int s = -1; s <= 1; s += 2) {
            double sway = Math.sin(t * .09 + s) * .1;
            Vec3 shoulder = p(s * .4, 2.85, -.05);
            Vec3 elbow = grab ? p(s * .95, 2.7, .45) : p(s * .85, 1.95, sway);
            Vec3 hand = grab ? p(s * .4, 3.0, 1.15) : p(s * .7, .75, .25 + sway);
            if (!grab) {
                double swing = Math.sin(walk * .9 + (s > 0 ? Math.PI : 0)) * speed;
                elbow = elbow.add(0, run * .35, swing * .4);
                hand = hand.add(0, run * .7, swing * .9);
            }
            if (climb) {
                double reach = Math.sin(t * .5 + s * 1.57);
                elbow = p(s * .8, 3.0 + reach * .3, .3);
                hand = p(s * .55, 3.7 + reach * .6, .5);
            }
            if (mode == UmbralEntity.KNOCK && s > 0) {
                elbow = p(.7, 2.6, .5);
                hand = p(.35, 3.0, .9 + Math.abs(Math.sin(t * .8)) * .25);
            }
            tube(pose, v, shoulder, elbow, .12, .08, SKIN, light);
            tube(pose, v, elbow, hand, .08, .05, SKIN, light);
            for (int f = -2; f <= 1; f++) {
                Vec3 tip = grab ? hand.add(-s * .28, f * .14, .12) : hand.add(f * .11, -.55, .14);
                tube(pose, v, hand, tip, .035, .003, SKIN, light);
            }
        }
        // Head: skull, hollow eye pits and a jaw that drops open
        double open = grab ? .5 + Math.sin(t * 1.7) * .05 : .14 + Math.max(0, Math.sin(t * .05)) * .1;
        Vec3 crown = p(0, 3.95, -.05), cheek = p(0, 3.45, .18);
        tube(pose, v, crown, p(0, 3.72, .12), .06, .27, SKIN, light);
        tube(pose, v, p(0, 3.72, .12), cheek, .27, .19, SKIN, light);
        tube(pose, v, p(0, 3.4, .22), p(0, 3.4 - open, .3), .15, .1, MAW, light);
        tube(pose, v, p(0, 3.4 - open, .3), p(0, 3.26 - open, .24), .14, .04, SKIN, light);
        for (int s = -1; s <= 1; s += 2) {
            tube(pose, v, p(s * .1, 3.66, .3), p(s * .11, 3.64, .385), .075, .02, 0x000000, light);
            tube(pose, v, p(s * .16, 3.88, -.05), p(s * .55, 4.4, -.3), .07, .004, SKIN, light);
        }
        for (int i = -3; i <= 3; i++) {
            double x = i * .045, z = .4 - Math.abs(i) * .02, len = i % 2 == 0 ? .14 : .09;
            tube(pose, v, p(x, 3.43, z), p(x, 3.43 - len, z + .01), .018, .001, BONE, light);
            tube(pose, v, p(x, 3.38 - open, z), p(x, 3.38 - open + len, z + .01), .018, .001, BONE, light);
        }
        // Writhing tendrils from the back
        for (int i = 0; i < 7; i++) {
            Vec3 a = p((i - 3) * .09, 2.7 - (i % 3) * .2, -.3);
            Vec3 b = a.add((i - 3) * .22 + Math.sin(t * .13 + i) * .2, -.3, -.45);
            Vec3 c = b.add(Math.sin(t * .17 + i * 2) * .3, -.6 + Math.cos(t * .11 + i) * .25, -.2);
            tube(pose, v, a, b, .06, .035, SKIN, light);
            tube(pose, v, b, c, .035, .002, SKIN, light);
        }
        pose.popPose();
    }

    private static Vec3 p(double x, double y, double z) {
        return new Vec3(x, y, z);
    }

    /** A smooth tapered limb from a to b. */
    private static void tube(PoseStack pose, VertexConsumer v, Vec3 a, Vec3 b, double ra, double rb,
                             int color, int light) {
        Vec3 axis = b.subtract(a).normalize();
        Vec3 side = axis.cross(Math.abs(axis.y) > .9 ? p(1, 0, 0) : p(0, 1, 0)).normalize();
        Vec3 up = axis.cross(side);
        Matrix4f m = pose.last().pose();
        Matrix3f n = pose.last().normal();
        ra += inflate;
        rb += inflate;
        for (int i = 0; i < SIDES; i++) {
            double a0 = Math.PI * 2 * i / SIDES, a1 = Math.PI * 2 * (i + 1) / SIDES;
            Vec3 n0 = side.scale(Math.cos(a0)).add(up.scale(Math.sin(a0)));
            Vec3 n1 = side.scale(Math.cos(a1)).add(up.scale(Math.sin(a1)));
            vertex(v, m, n, a.add(n0.scale(ra)), n0, color, light);
            vertex(v, m, n, a.add(n1.scale(ra)), n1, color, light);
            vertex(v, m, n, b.add(n1.scale(rb)), n1, color, light);
            vertex(v, m, n, b.add(n0.scale(rb)), n0, color, light);
        }
    }

    private static void vertex(VertexConsumer v, Matrix4f m, Matrix3f n, Vec3 at, Vec3 normal,
                               int color, int light) {
        v.vertex(m, (float) at.x, (float) at.y, (float) at.z)
                .color(color >> 16 & 255, color >> 8 & 255, color & 255, alpha).uv(.5f, .5f)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light)
                .normal(n, (float) normal.x, (float) normal.y, (float) normal.z).endVertex();
    }

    @Override
    public ResourceLocation getTextureLocation(UmbralEntity e) {
        return FLAT;
    }
}
