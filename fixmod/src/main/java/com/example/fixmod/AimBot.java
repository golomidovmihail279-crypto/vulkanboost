package com.example.fixmod;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.passive.CowEntity;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

public final class AimBot {
    private AimBot() {}

    public static void tick(MinecraftClient client) {
        if (!FixModConfig.isFix() || client.player == null || client.world == null
                || client.interactionManager == null) return;

        FixModConfig config = FixModConfig.get();
        if (!config.aimbotEnabled && !config.autoHitEnabled) return;

        ClientPlayerEntity player = client.player;
        double radius = Math.max(1.0, Math.min(config.searchRadius, 64.0));
        Box search = player.getBoundingBox().expand(radius);
        CowEntity target = null;
        double nearest = radius * radius;

        for (Entity entity : client.world.getEntitiesByClass(CowEntity.class, search, Entity::isAlive)) {
            double distance = player.squaredDistanceTo(entity);
            if (distance < nearest) {
                nearest = distance;
                target = (CowEntity) entity;
            }
        }
        if (target == null) return;

        Vec3d delta = target.getBoundingBox().getCenter().subtract(player.getEyePos());
        double horizontal = Math.sqrt(delta.x * delta.x + delta.z * delta.z);
        float yaw = (float) Math.toDegrees(Math.atan2(-delta.x, delta.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(delta.y, horizontal));

        if (config.aimbotEnabled) {
            player.setYaw(yaw);
            player.setPitch(pitch);
        }

        double reach = Math.max(1.0, Math.min(config.reach, 6.0));
        if (config.autoHitEnabled
                && player.getEyePos().squaredDistanceTo(target.getBoundingBox().getCenter()) <= reach * reach
                && player.getAttackCooldownProgress(0.5f) >= 0.95f) {
            client.interactionManager.attackEntity(player, target);
            player.swingHand(Hand.MAIN_HAND);
        }
    }
}
