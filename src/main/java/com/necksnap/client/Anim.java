package com.necksnap.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.necksnap.NeckSnapMod;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HeadedModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.QuadrupedModel;
import com.necksnap.mixin.QuadrupedModelAccessor;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

/** Keyframed choreography. Angles are radians. Edit the tables to retime or repose. */
public class Anim {
    // Attacker columns: tick | right arm x,y,z | left arm x,y,z | torso twist | head x | stance
    private static final float[][] GRAB_A = {
        { 0,  0,0,0,              0,0,0,              0,     0,    0},
        { 5, -1.70f, .35f, .50f, -2.00f,-.20f,-.50f,   0,    .10f, .25f},  // reach around
        { 9, -1.45f,-.75f,0,     -1.75f, .60f,0,      0,    .22f, .40f}};  // arm across throat
    private static final float[][] SNAP_A = {
        { 0, -1.45f,-.75f,0,     -1.75f, .60f,0,      0,    .22f, .40f},
        { 4, -1.45f,-.75f,0,     -2.35f, .60f,0,     -.30f,  .22f, .40f},  // hand to crown, wind up
        { 7, -1.60f, .45f,.25f,  -2.05f,1.05f,0,      .50f,  .08f, .45f},  // SNAP
        {10, -1.55f, .40f,.35f,  -1.95f, .80f,-.20f,  .40f,  .05f, .40f},
        {15, -1.35f, .30f,1.25f, -1.35f,-.30f,-1.25f, .05f, 0,    .30f},  // let go, arms open
        {26,  0,0,0,              0,0,0,              0,     0,    0}};
    // Victim columns: tick | head x,y,z | right arm x,z | left arm x,z | legs x | drop (blocks) | tilt (degrees)
    private static final float[][] GRAB_V = {
        { 0,  0,0,0,              0,0,          0,0,          0,     0,    0},
        { 5, -.25f,0,0,          -.60f,.30f,   -.60f,-.30f,   0,     0,   -4},
        { 9, -.40f,-.20f,0,     -1.95f,-.20f, -1.95f,.20f,    .10f,  0,   -7}};  // claws at the arm
    private static final float[][] SNAP_V = {
        { 0, -.40f,-.20f,0,     -1.95f,-.20f, -1.95f,.20f,    .10f,  0,   -7},
        { 5, -.40f,-.60f,-.10f, -2.10f,-.25f, -2.05f,.25f,   -.20f,  0,   -9},
        { 7,  .05f,1.90f,.45f,  -1.30f,.45f,  -1.20f,-.45f,   0,     0,   -5},  // neck twists
        {12,  .30f,1.75f,.60f,   -.20f,.15f,   -.15f,-.15f,   0,   .05f,  0},
        {17,  .55f,1.60f,.60f,    0,.10f,       0,-.10f,    -.45f,  .18f,  8},  // knees go
        {26,  .80f,1.40f,.65f,   -.30f,.20f,   -.20f,-.20f, -1.30f, .62f, 32}};

    // Knife attacker columns add: lunge (blocks) | kick | wrist roll (radians, -1.55 turns the reversed blade inward)
    private static final float[][][] KNIFE_A = {
      { // FRONT: two hooking rib stabs, then down into the neck
        { 0,  0,0,0,              0,0,0,             0,    0,    0,    0,   0,   0},
        { 4, -1.10f,.60f,.60f,   -1.55f,.35f,0,    .35f, .15f, .35f,  0,   0, -1.50f},
        { 7, -1.05f,-.65f,0,     -1.55f,.35f,0,   -.35f, .28f, .45f, .16f, 0, -1.55f}, // rib 1
        {10, -1.10f,.55f,.55f,   -1.55f,.35f,0,    .32f, .22f, .45f, .05f, 0, -1.50f},
        {12, -1.05f,-.75f,0,     -1.55f,.35f,0,   -.40f, .30f, .45f, .18f, 0, -1.55f}, // rib 2
        {16, -2.75f,-.10f,.15f,  -1.55f,.35f,0,    .30f, .05f, .40f,  0,   0, -.30f},  // raise
        {19, -1.85f,-.55f,0,     -1.55f,.35f,0,   -.35f, .20f, .50f, .20f, 0, -.30f},  // neck
        {23, -1.85f,-.55f,0,     -1.55f,.35f,0,   -.35f, .20f, .50f, .20f, 0, -.30f},
        {26, -2.40f,.15f,.30f,   -1.40f,.20f,0,    .30f, .05f, .30f,  0,   0, -.30f},  // pull out
        {36,  0,0,0,              0,0,0,             0,    0,    0,    0,   0,   0}},
      { // BACK: cover the mouth, hook one stab into the side of the neck
        { 0,  0,0,0,              0,0,0,             0,    0,    0,    0,   0,   0},
        { 6, -1.40f,.70f,.80f,   -1.85f,.60f,0,    .35f, .10f, .35f,  0,   0, -1.55f},
        {11, -1.65f,-.85f,0,     -1.90f,.60f,0,   -.40f, .22f, .45f, .10f, 0, -1.55f},
        {18, -1.65f,-.85f,0,     -1.90f,.60f,0,   -.40f, .25f, .45f, .10f, 0, -1.55f},
        {22, -1.35f,.60f,.70f,   -1.80f,.55f,0,    .30f, .15f, .35f,  0,   0, -1.55f},
        {32,  0,0,0,              0,0,0,             0,    0,    0,    0,   0,   0}},
      { // FRONT BUTCHER: swift stab into the neck, slit forward
        { 0,  0,0,0,              0,0,0,             0,    0,    0,    0,   0,   0},
        { 6, -2.80f,.05f,.20f,   -1.55f,.35f,0,    .45f, .05f, .35f,  0,   0,   0},
        { 9, -1.80f,-.50f,0,     -1.55f,.35f,0,   -.40f, .22f, .55f, .26f, 0, -.20f},
        {16, -1.80f,-.50f,0,     -1.50f,.35f,0,   -.40f, .22f, .55f, .26f, 0, -.20f},
        {19, -1.50f,.75f,.30f,   -1.30f,.20f,0,    .55f, .15f, .55f, .28f, 0, -1.00f}, // slit
        {24, -1.20f,.90f,.60f,    -.80f,0,-.30f,   .50f, .05f, .35f, .08f, 0, -1.00f},
        {34,  0,0,0,              0,0,0,             0,    0,    0,    0,   0,   0}},
      { // BACK BUTCHER: one clean stab into the nape, rip it out sideways
        { 0,  0,0,0,              0,0,0,             0,    0,    0,    0,   0,   0},
        { 6, -1.60f,.20f,.45f,   -1.85f,.60f,0,    .15f, .05f, .35f,  0,   0,   0},
        {10, -2.85f,0,.25f,      -1.90f,.60f,0,    .30f,-.20f, .40f,  0,   0,   0},
        {13, -1.95f,-.45f,0,     -1.90f,.60f,0,   -.30f, .32f, .55f, .16f, 0,   0},
        {21, -1.92f,-.45f,0,     -1.90f,.60f,0,   -.32f, .32f, .55f, .16f, 0,   0},
        {25, -1.60f,.95f,.35f,   -1.90f,.45f,0,    .60f, .15f, .45f, .05f, 0, -.50f},  // slit off
        {30, -1.00f,.80f,.70f,   -1.00f,0,-.50f,   .35f, .05f, .30f,  0,   0, -.30f},
        {42,  0,0,0,              0,0,0,             0,    0,    0,    0,   0,   0}}};
    // Knife victim columns match GRAB_V. Negative tilt falls backward.
    private static final float[][][] KNIFE_V = {
      { { 0,  0,0,0,              0,0,          0,0,          0,     0,    0},
        { 4, -.15f,0,0,          -.60f,.30f,   -.60f,-.30f,   0,     0,   -3},
        { 7,  .45f,.15f,0,       -.80f,-.30f,  -.80f,.30f,  -.15f,  .05f, 12},
        {10,  .20f,0,0,          -.90f,-.20f,  -.90f,.20f,  -.10f,  .05f,  5},
        {12,  .60f,-.15f,0,      -.75f,-.35f,  -.75f,.35f,  -.30f,  .12f, 16},
        {16,  .35f,0,0,         -1.00f,-.20f, -1.00f,.20f,  -.30f,  .12f,  8},
        {19, -.60f,.45f,.30f,   -1.90f,-.25f, -1.85f,.25f,   .15f,  .08f,-14},
        {23, -.50f,.40f,.35f,   -1.70f,-.25f, -1.65f,.25f,  -.20f,  .12f,-11},
        {27,  .15f,.25f,.40f,    -.90f,.50f,   -.80f,-.50f,  -.40f,  .20f,-22},
        {36, -.60f,.20f,.50f,    -.30f,1.10f,  -.20f,-1.0f,  -.40f,  .30f,-64}},
      { { 0,  0,0,0,              0,0,          0,0,          0,     0,    0},
        { 6, -.45f,0,0,         -1.90f,-.20f, -1.90f,.20f,    0,     0,   -8},
        {11, -.20f,-.30f,-.60f, -1.20f,.60f,  -1.20f,-.60f,  .30f,  .02f,-14},
        {18, -.30f,-.30f,-.55f, -1.80f,-.20f, -1.80f,.20f,  -.25f,  .10f, -9},
        {23,  .40f,-.20f,-.40f,  -.60f,.25f,   -.60f,-.25f,  -.70f,  .30f,  8},
        {32,  .75f,-.20f,-.30f,  -.20f,.20f,   -.15f,-.20f, -1.20f,  .60f, 36}},
      { { 0,  0,0,0,              0,0,          0,0,          0,     0,    0},
        { 6, -.20f,0,0,          -.70f,.30f,   -.70f,-.30f,   0,     0,   -4},
        { 9, -.75f,0,.10f,      -1.50f,.60f,  -1.50f,-.60f,  .20f,  .02f,-16},
        {16, -.65f,0,.15f,      -1.95f,-.30f, -1.95f,.30f,  -.15f,  .08f,-10},
        {19,  .30f,-.55f,-.40f, -1.20f,.50f,  -1.20f,-.50f,  .20f,  .08f, 10},
        {25,  .25f,-.30f,-.25f, -2.10f,-.45f, -2.10f,.45f,  -.40f,  .22f,-20},
        {34, -.60f,0,.30f,       -.80f,.90f,   -.80f,-.90f,  -.30f,  .38f,-76}},
      { { 0,  0,0,0,              0,0,          0,0,          0,     0,    0},
        { 6, -.45f,0,0,         -1.90f,-.20f, -1.90f,.20f,    0,     0,   -8},
        {10, -.35f,0,0,         -2.00f,-.20f, -2.00f,.20f,  -.15f,  0,    -9},
        {13,  .75f,0,0,          -.20f,.90f,   -.20f,-.90f,   .25f,  .05f, 10},
        {21,  .80f,.10f,0,       -.15f,.60f,   -.15f,-.60f,  -.30f,  .14f,  8},
        {25,  .50f,.80f,.70f,    -.50f,.50f,   -.50f,-.50f,  -.50f,  .24f,  6},
        {31,  .90f,.50f,.50f,    -.30f,.25f,   -.30f,-.25f, -1.20f,  .50f, 28},
        {42,  .90f,.30f,.45f,    -.30f,.30f,   -.30f,-.30f, -1.30f,  .48f, 68}}};

    private static final float REVERSE = 3.3F; // turns the blade to the pinky side of the fist

    /** Third person: a dagger is always held in reverse grip; executions add a wrist roll. */
    public static void grip(LivingEntity entity, ItemStack stack, HumanoidArm arm, PoseStack pose) {
        if (!NeckSnapMod.isDagger(stack)) return;
        ClientHandler.Active s = ClientHandler.get(entity);
        if (s != null && !s.victim && s.move >= NeckSnapMod.KNIFE && arm == entity.getMainArm()) {
            float t = s.time(Minecraft.getInstance().getFrameTime());
            float w = Mth.clamp((NeckSnapMod.length(s.move) - t) / 5F, 0, 1);
            pose.mulPose(Axis.ZP.rotation(sample(false, s.move, t)[11] * w));
        }
        pose.mulPose(Axis.XP.rotation(REVERSE));
    }

    /** First person: lift the hand item and point the blade down. */
    public static void firstPerson(ItemStack stack, boolean leftHand, PoseStack pose) {
        if (!NeckSnapMod.isDagger(stack)) return;
        pose.translate(leftHand ? -0.07F : 0.07F, 0.3F, 0);
        pose.mulPose(Axis.ZP.rotationDegrees(leftHand ? 15 : -15));
        pose.mulPose(Axis.XP.rotationDegrees(200));
        pose.translate(leftHand ? 0.07F : -0.07F, 0, 0);
    }

    public static float[] sample(boolean victim, int phase, float t) {
        boolean snap = phase == NeckSnapMod.SNAP;
        boolean knife = phase >= NeckSnapMod.KNIFE;
        float[][] k = knife ? (victim ? KNIFE_V : KNIFE_A)[phase - NeckSnapMod.KNIFE]
                : victim ? (snap ? SNAP_V : GRAB_V) : (snap ? SNAP_A : GRAB_A);
        float raw = t;
        t = Mth.clamp(t, 0, k[k.length - 1][0]);
        int i = 1;
        while (i < k.length - 1 && t > k[i][0]) i++;
        float f = Mth.clamp((t - k[i - 1][0]) / (k[i][0] - k[i - 1][0]), 0, 1);
        if (NeckSnapMod.isStrike(phase, (int) k[i][0])) f = f * f * f; // strikes hit fast
        else f = f * f * (3 - 2 * f);
        float[] out = new float[12]; // unused columns stay 0
        for (int c = 0; c < k[0].length - 1; c++) out[c] = Mth.lerp(f, k[i - 1][c + 1], k[i][c + 1]);

        if (phase == NeckSnapMod.CHOKE && raw > NeckSnapMod.GRAB_TICKS) { // living loop while the choke is held
            float held = raw - NeckSnapMod.GRAB_TICKS;
            if (victim) {
                float fight = Math.max(.3f, 1 - held / 160F); // the struggle weakens
                out[1] += Mth.sin(held * .5f) * .25f * fight;
                out[3] += Mth.sin(held * .9f) * .25f * fight;
                out[5] -= Mth.sin(held * .9f) * .25f * fight;
                out[7] += Mth.sin(held * .7f) * .55f * fight; // kicking
            } else {
                float squeeze = Mth.sin(held * .35f) * .05f;
                out[1] -= squeeze;
                out[4] += squeeze;
                out[7] += Mth.sin(held * .2f) * .03f;
            }
        }
        return out;
    }

    // Vanilla never resets head roll, and one model is shared by every mob of a type, so undo ours.
    private static final Set<ModelPart> TILTED = Collections.newSetFromMap(new WeakHashMap<>());

    private static ModelPart head(EntityModel<?> model) {
        if (model instanceof HeadedModel h) return h.getHead();
        if (model instanceof QuadrupedModel<?>) return ((QuadrupedModelAccessor) model).necksnap$head();
        if (model instanceof HierarchicalModel<?> h) return h.getAnyDescendantWithName("head").orElse(null);
        return null;
    }

    private static void straighten(EntityModel<?> model) {
        ModelPart head = head(model);
        if (head != null && TILTED.remove(head)) {
            head.zRot = 0;
            if (model instanceof HumanoidModel<?> m) m.hat.zRot = 0;
        }
    }

    private static void set(ModelPart p, float w, float x, float y, float z) {
        p.xRot = Mth.lerp(w, p.xRot, x);
        p.yRot = Mth.lerp(w, p.yRot, y);
        p.zRot = Mth.lerp(w, p.zRot, z);
    }

    public static void apply(Entity entity, EntityModel<?> model, float partial) {
        ClientHandler.Active s = ClientHandler.get(entity);
        straighten(model);
        if (s == null) return;
        float t = s.time(partial);
        int move = s.move;
        boolean choke = move == NeckSnapMod.CHOKE, snap = move == NeckSnapMod.SNAP;
        float[] v = sample(s.victim, move, t);
        float w = choke ? Mth.clamp(t / 4F, 0, 1) : snap && s.victim ? 1
                : s.victim ? Mth.clamp(t / 3F, 0, 1)
                : Mth.clamp((NeckSnapMod.length(move) - t) / 5F, 0, 1) * (snap ? 1 : Mth.clamp(t / 3F, 0, 1));
        if (s.victim) {
            ModelPart head = head(model);
            if (head != null) {
                set(head, w, v[0], v[1], v[2]);
                TILTED.add(head);
            }
            if (model instanceof HumanoidModel<?> m) {
                m.hat.copyFrom(m.head);
                set(m.rightArm, w, v[3], -.15f, v[4]);
                set(m.leftArm, w, v[5], .15f, v[6]);
                set(m.rightLeg, w, v[7], .10f, .06f);
                set(m.leftLeg, w, choke ? -v[7] : v[7] * .8f, -.10f, -.06f);
            }
        } else if (model instanceof HumanoidModel<?> m) {
            float twist = v[6] * w;
            m.body.yRot = twist;
            m.rightArm.x = -Mth.cos(twist) * 5; m.rightArm.z = Mth.sin(twist) * 5;
            m.leftArm.x = Mth.cos(twist) * 5;   m.leftArm.z = -Mth.sin(twist) * 5;
            float shake = choke && t > NeckSnapMod.GRAB_TICKS || snap && t < 5 ? Mth.sin(t * 2.6f) * .025f : 0; // strain
            set(m.rightArm, w, v[0] + shake + s.aim, v[1] + twist, v[2]);
            set(m.leftArm, w, v[3] - shake + s.aim, v[4] + twist, v[5]);
            set(m.head, w, v[7] + s.aim * .4f, twist * .5f, -.12f);
            TILTED.add(m.head);
            m.hat.copyFrom(m.head);
            set(m.rightLeg, w, v[10] > .05f ? -v[10] : v[8], 0, .05f);
            set(m.leftLeg, w, -v[8], 0, -.05f);
        }
        if (model instanceof PlayerModel<?> p) {
            p.rightSleeve.copyFrom(p.rightArm); p.leftSleeve.copyFrom(p.leftArm);
            p.rightPants.copyFrom(p.rightLeg);  p.leftPants.copyFrom(p.leftLeg);
            p.jacket.copyFrom(p.body);
        }
    }
}
