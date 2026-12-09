package ac.grim.grimac.events.packets;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.utils.anticheat.LogUtil;
import ac.grim.grimac.utils.anticheat.MessageUtil;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPluginMessage;
import com.google.common.collect.Iterables;
import com.google.common.io.ByteArrayDataInput;
import com.google.common.io.ByteArrayDataOutput;
import com.google.common.io.ByteStreams;
import lombok.Getter;
import net.kyori.adventure.text.Component;
import org.yaml.snakeyaml.Yaml;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// TODO (Cross-Platform) ensure this is correct, and modify to only check appropriate files for each platform
public class ProxyAlertMessenger extends PacketListenerAbstract {
    @Getter private static boolean usingProxy;
    private static boolean warnedNoSecret;

    public ProxyAlertMessenger() {
        usingProxy = ProxyAlertMessenger.getBooleanFromFile("spigot.yml", "settings.bungeecord")
                || ProxyAlertMessenger.getBooleanFromFile("paper.yml", "settings.velocity-support.enabled")
                || (PacketEvents.getAPI().getServerManager().getVersion().isNewerThanOrEquals(ServerVersion.V_1_19) && ProxyAlertMessenger.getBooleanFromFile("config/paper-global.yml", "proxies.velocity.enabled"));

        if (usingProxy) {
            LogUtil.info("Registering an outgoing plugin channel...");
            GrimAPI.INSTANCE.getPlatformServer().registerOutgoingPluginChannel("BungeeCord");
        }
    }

    public static void sendPluginMessage(String message) {
        if (message == null || !canSendAlerts())
            return;

        final byte[] payload;
        try (ByteArrayOutputStream messageBytes = new ByteArrayOutputStream();
             DataOutputStream data = new DataOutputStream(messageBytes)) {
            data.writeUTF(message);
            payload = messageBytes.toByteArray();
        } catch (IOException exception) {
            LogUtil.error("Something went wrong whilst forwarding an alert to other servers!", exception);
            return;
        }

        if (payload.length == 0 || payload.length > 8192) {
            LogUtil.warn("Refusing to forward an oversized proxy alert (" + payload.length + " bytes).");
            return;
        }

        ByteArrayDataOutput out = ByteStreams.newDataOutput();
        out.writeUTF("Forward");
        out.writeUTF("ONLINE");

        String secret = getSecret();
        if (secret.isEmpty()) {
            // Keep the old wire format for compatibility with older receivers. New receivers reject
            // this unless the admin explicitly enables unauthenticated alerts.
            out.writeUTF("GRIMAC");
        } else {
            String mac = hmacSha256Hex(secret, payload);
            if (mac == null) return;
            out.writeUTF("GRIMAC2");
            out.writeUTF(mac);
        }

        out.writeShort(payload.length);
        out.write(payload);

        var first = Iterables.getFirst(GrimAPI.INSTANCE.getPlatformPlayerFactory().getOnlinePlayers(), null);
        if (first == null) return; // player disconnected between canSendAlerts() and here
        first.sendPluginMessage("BungeeCord", out.toByteArray());
    }

    public static boolean canSendAlerts() {
        return usingProxy && GrimAPI.INSTANCE.getConfigManager().getConfig().getBooleanElse("alerts.proxy.send", false) && !GrimAPI.INSTANCE.getPlatformPlayerFactory().getOnlinePlayers().isEmpty();
    }

    public static boolean canReceiveAlerts() {
        if (!usingProxy
                || !GrimAPI.INSTANCE.getConfigManager().getConfig().getBooleanElse("alerts.proxy.receive", false)
                || !GrimAPI.INSTANCE.getAlertManager().hasAlertListeners()) {
            return false;
        }

        if (getSecret().isEmpty() && !allowUnauthenticated()) {
            if (!warnedNoSecret) {
                warnedNoSecret = true;
                LogUtil.warn("Proxy alert receiving is enabled, but alerts.proxy.secret is empty. "
                        + "Receiving is disabled to prevent players from spoofing proxy alerts. "
                        + "Set the same secret on every backend, or set alerts.proxy.allow-unauthenticated: true "
                        + "if you understand the risk.");
            }
            return false;
        }

        return true;
    }

    // TODO (Cross-Platform) check if new getBooleanFromFile impl is correct
    private static boolean getBooleanFromFile(String pathToFile, String pathToValue) {
        File file = new File(pathToFile);
        if (!file.exists()) return false;

        try (InputStream in = new FileInputStream(file)) {
            Object current = new Yaml().load(in);

            for (String part : pathToValue.split("\\.")) {
                if (!(current instanceof Map map)) return false;
                current = map.get(part);
            }

            return Boolean.TRUE.equals(current);
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    public void onPacketReceive(final PacketReceiveEvent event) {
        if (event.getPacketType() != PacketType.Play.Client.PLUGIN_MESSAGE || !canReceiveAlerts())
            return;

        WrapperPlayClientPluginMessage wrapper = new WrapperPlayClientPluginMessage(event);

        if (!wrapper.getChannelName().equals("BungeeCord") && !wrapper.getChannelName().equals("bungeecord:main"))
            return;

        ByteArrayDataInput in = ByteStreams.newDataInput(wrapper.getData());

        try {
            String subChannel = in.readUTF();
            final String alert;

            if (subChannel.equals("GRIMAC2")) {
                String secret = getSecret();
                if (secret.isEmpty()) return;

                String receivedMac = in.readUTF();
                if (receivedMac.length() != 64) return;

                byte[] payload = readPayload(in, wrapper.getData());
                if (payload == null) return;

                String expectedMac = hmacSha256Hex(secret, payload);
                if (expectedMac == null
                        || !MessageDigest.isEqual(expectedMac.getBytes(StandardCharsets.UTF_8),
                        receivedMac.getBytes(StandardCharsets.UTF_8))) {
                    return;
                }

                alert = new DataInputStream(new ByteArrayInputStream(payload)).readUTF();
            } else if (subChannel.equals("GRIMAC") && allowUnauthenticated()) {
                // Legacy format, accepted only when explicitly opted in.
                byte[] payload = readPayload(in, wrapper.getData());
                if (payload == null) return;
                alert = new DataInputStream(new ByteArrayInputStream(payload)).readUTF();
            } else {
                return;
            }

            Component message = MessageUtil.miniMessage(alert);
            GrimAPI.INSTANCE.getAlertManager().sendAlert(stripInteractiveEvents(message), null);
        } catch (Exception exception) {
            // Malformed proxy messages must never propagate into the packet pipeline.
            LogUtil.warn("Ignored malformed proxy alert message: " + exception.getClass().getSimpleName());
        }
    }

    private static byte[] readPayload(ByteArrayDataInput in, byte[] packetData) throws IOException {
        short length = in.readShort();
        // The forwarded payload is untrusted input; reject negative/oversized lengths before allocating,
        // otherwise a malicious plugin message can trigger a NegativeArraySizeException.
        if (length < 0 || length > 8192 || length > packetData.length) return null;

        byte[] payload = new byte[length];
        in.readFully(payload);
        return payload;
    }

    private static Component stripInteractiveEvents(Component component) {
        Component safe = component.clickEvent(null).hoverEvent(null);
        if (!component.children().isEmpty()) {
            List<Component> children = new ArrayList<>(component.children().size());
            for (Component child : component.children()) {
                children.add(stripInteractiveEvents(child));
            }
            safe = safe.children(children);
        }
        return safe;
    }

    private static String getSecret() {
        String secret = GrimAPI.INSTANCE.getConfigManager().getConfig()
                .getStringElse("alerts.proxy.secret", "");
        return secret == null ? "" : secret.trim();
    }

    private static boolean allowUnauthenticated() {
        return GrimAPI.INSTANCE.getConfigManager().getConfig()
                .getBooleanElse("alerts.proxy.allow-unauthenticated", false);
    }

    private static String hmacSha256Hex(String secret, byte[] payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] digest = mac.doFinal(payload);
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (Exception e) {
            LogUtil.error("Failed to compute proxy alert signature (" + e.getClass().getSimpleName() + ")");
            return null;
        }
    }
}
