package ac.grim.grimac.ml;

import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.item.type.ItemType;
import com.github.retrooper.packetevents.protocol.item.type.ItemTypes;
import com.github.retrooper.packetevents.protocol.nbt.NBTCompound;
import com.github.retrooper.packetevents.protocol.nbt.NBTInt;
import com.github.retrooper.packetevents.protocol.nbt.NBTIntArray;
import com.github.retrooper.packetevents.protocol.nbt.NBTList;
import com.github.retrooper.packetevents.protocol.nbt.NBTString;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.player.TextureProperty;
import com.github.retrooper.packetevents.protocol.player.UserProfile;
import io.github.retrooper.packetevents.adventure.serializer.gson.GsonComponentSerializer;
import io.github.retrooper.packetevents.adventure.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class MlItems {
    private static final GsonComponentSerializer GSON = GsonComponentSerializer.gson();

    private MlItems() {
    }

    public static ItemStack item(GrimPlayer viewer, String material, String name, List<String> lore) {
        return build(viewer, type(material), name, lore, null);
    }

    public static ItemStack head(GrimPlayer viewer, GrimPlayer target, String name, List<String> lore) {
        return build(viewer, ItemTypes.PLAYER_HEAD, name, lore, target == null ? null : target.user.getProfile());
    }

    public static ItemStack head(GrimPlayer viewer, String playerName, String name, List<String> lore) {
        ItemStack stack = build(viewer, ItemTypes.PLAYER_HEAD, name, lore, null);
        if (viewer != null && viewer.getClientVersion().isNewerThanOrEquals(ClientVersion.V_1_20_5)) {
            return stack;
        }
        NBTCompound tag = stack.getOrCreateTag();
        tag.setTag("SkullOwner", new NBTString(playerName == null ? "Steve" : playerName));
        return stack;
    }

    private static ItemStack build(GrimPlayer viewer, ItemType type, String name, List<String> lore, UserProfile profile) {
        ClientVersion version = viewer == null ? null : viewer.getClientVersion();
        if (version != null && version.isNewerThanOrEquals(ClientVersion.V_1_20_5)) {
            return buildModern(version, type, name, lore, profile);
        }
        return buildLegacy(version, type, name, lore, profile);
    }

    private static ItemStack buildLegacy(ClientVersion version, ItemType type, String name, List<String> lore, UserProfile profile) {
        NBTCompound root = new NBTCompound();
        NBTCompound display = new NBTCompound();
        display.setTag("Name", new NBTString(json(name)));
        NBTList<NBTString> loreTags = NBTList.createStringList();
        if (lore != null) {
            for (String line : lore) loreTags.addTag(new NBTString(json(line)));
        }
        display.setTag("Lore", loreTags);
        root.setTag("display", display);
        root.setTag("HideFlags", new NBTInt(63));

        if (profile != null) {
            NBTCompound owner = new NBTCompound();
            owner.setTag("Id", new NBTIntArray(uuidInts(profile.getUUID())));
            owner.setTag("Name", new NBTString(profile.getName() == null ? "Player" : profile.getName()));
            NBTCompound properties = new NBTCompound();
            NBTList<NBTCompound> textures = NBTList.createCompoundList();
            for (TextureProperty property : profile.getTextureProperties()) {
                if (property == null || !"textures".equals(property.getName())) continue;
                NBTCompound texture = new NBTCompound();
                texture.setTag("Value", new NBTString(property.getValue()));
                if (property.getSignature() != null && !property.getSignature().isEmpty()) {
                    texture.setTag("Signature", new NBTString(property.getSignature()));
                }
                textures.addTag(texture);
            }
            properties.setTag("textures", textures);
            owner.setTag("Properties", properties);
            root.setTag("SkullOwner", owner);
        }

        return ItemStack.builder()
                .type(type)
                .amount(1)
                .nbt(root)
                .version(version)
                .build();
    }

    private static ItemStack buildModern(ClientVersion version, ItemType type, String name, List<String> lore, UserProfile profile) {
        Component nameComponent = LegacyComponentSerializer.legacyAmpersand().deserialize(name == null ? "" : name.replace('\u00A7','&').replace((char)0x15,'&'));
        List<Component> loreComponents = new ArrayList<>();
        if (lore != null) {
            for (String line : lore) {
                loreComponents.add(LegacyComponentSerializer.legacyAmpersand().deserialize(line == null ? "" : line.replace('\u00A7','&').replace((char)0x15,'&')));
            }
        }
        ItemStack stack = ItemStack.builder()
                .type(type)
                .amount(1)
                .version(version)
                .component(com.github.retrooper.packetevents.protocol.component.ComponentTypes.CUSTOM_NAME, nameComponent)
                .component(com.github.retrooper.packetevents.protocol.component.ComponentTypes.LORE, new com.github.retrooper.packetevents.protocol.component.builtin.item.ItemLore(loreComponents))
                .build();
        return stack;
    }

    private static String json(String text) {
        String legacy = text == null ? "" : text.replace('\u00A7','&').replace((char)0x15,'&');
        Component component = LegacyComponentSerializer.legacyAmpersand().deserialize(legacy);
        return GSON.serialize(component);
    }

    private static ItemType type(String material) {
        String key = material == null ? "paper" : material.trim().toLowerCase(Locale.ROOT);
        ItemType type = ItemTypes.getByName(key);
        if (type == null && !key.contains(":")) type = ItemTypes.getByName("minecraft:" + key);
        return type == null ? ItemTypes.PAPER : type;
    }

    private static int[] uuidInts(UUID uuid) {
        if (uuid == null) return new int[]{0, 0, 0, 0};
        long most = uuid.getMostSignificantBits();
        long least = uuid.getLeastSignificantBits();
        return new int[]{(int) (most >> 32), (int) most, (int) (least >> 32), (int) least};
    }
}
