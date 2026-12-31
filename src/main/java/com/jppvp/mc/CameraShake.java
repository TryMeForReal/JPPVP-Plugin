package com.jppvp.mc;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.logging.Logger;

import org.bukkit.entity.Player;

/**
 * Sends relative player-rotation packets without requiring ProtocolLib or PacketEvents.
 *
 * This uses Paper 1.21.11's Mojang-mapped runtime classes through reflection so the
 * plugin does not need to bundle or declare an external packet library.
 */
final class CameraShake {
    private final Logger logger;
    private final Constructor<?> packetConstructor;
    private final Method getHandleMethod;
    private final Field connectionField;
    private final Method sendMethod;
    private boolean warned;

    CameraShake(Logger logger) {
        this.logger = logger;

        Constructor<?> resolvedConstructor = null;
        Method resolvedGetHandle = null;
        Field resolvedConnection = null;
        Method resolvedSend = null;

        try {
            Class<?> packetClass = Class.forName(
                    "net.minecraft.network.protocol.game.ClientboundPlayerRotationPacket");
            resolvedConstructor = packetClass.getConstructor(
                    float.class, boolean.class, float.class, boolean.class);

            Class<?> craftPlayerClass = Class.forName("org.bukkit.craftbukkit.entity.CraftPlayer");
            resolvedGetHandle = craftPlayerClass.getMethod("getHandle");

            Class<?> serverPlayerClass = resolvedGetHandle.getReturnType();
            resolvedConnection = serverPlayerClass.getField("connection");
            Class<?> connectionClass = resolvedConnection.getType();

            for (Method method : connectionClass.getMethods()) {
                if (method.getName().equals("send")
                        && method.getParameterCount() == 1
                        && method.getParameterTypes()[0].isAssignableFrom(packetClass)) {
                    resolvedSend = method;
                    break;
                }
            }

            if (resolvedSend == null) {
                throw new NoSuchMethodException("Could not find the packet send method.");
            }
        } catch (ReflectiveOperationException | LinkageError exception) {
            logger.warning("Camera shake packets are unavailable on this server: "
                    + exception.getMessage());
        }

        this.packetConstructor = resolvedConstructor;
        this.getHandleMethod = resolvedGetHandle;
        this.connectionField = resolvedConnection;
        this.sendMethod = resolvedSend;
    }

    boolean isAvailable() {
        return packetConstructor != null
                && getHandleMethod != null
                && connectionField != null
                && sendMethod != null;
    }

    /**
     * Applies a relative rotation delta. Relative packet flags preserve the player's
     * current camera direction and normal movement input instead of setting an
     * absolute yaw/pitch or teleporting the player.
     */
    void sendRelativeRotation(Player player, float yawDelta, float pitchDelta) {
        if (!isAvailable() || player == null || !player.isOnline()) {
            return;
        }

        try {
            Object packet = packetConstructor.newInstance(
                    yawDelta, true, pitchDelta, true);
            Object serverPlayer = getHandleMethod.invoke(player);
            Object connection = connectionField.get(serverPlayer);
            sendMethod.invoke(connection, packet);
        } catch (ReflectiveOperationException | RuntimeException exception) {
            if (!warned) {
                warned = true;
                logger.warning("Could not send a camera shake packet: " + exception.getMessage());
            }
        }
    }
}
