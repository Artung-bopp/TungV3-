package it.patternmod;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal;

public class PatternMod implements ClientModInitializer {
    /** Un tick (1/20 di secondo): tasti premuti, sguardo e slot. */
    public record Frame(int keys, float yaw, float pitch, int slot) {}

    static final Map<String, List<Frame>> patterns = new LinkedHashMap<>();
    static String selected;

    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("patternmod.json");
    private static final Gson GSON = new Gson();

    private List<Frame> recording;
    private String recordingName;
    private List<Frame> playing;
    private int index;
    private float startYaw;

    @Override
    public void onInitializeClient() {
        load();
        KeyBinding.Category category = KeyBinding.Category.create(Identifier.of("patternmod", "main"));
        KeyBinding menu = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.patternmod.menu", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_M, category));
        KeyBinding play = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.patternmod.play", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_K, category));

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) -> dispatcher.register(
                literal("pattern")
                        .executes(c -> { toggleRecording(null); return 1; })
                        .then(argument("nome", StringArgumentType.greedyString())
                                .executes(c -> { toggleRecording(StringArgumentType.getString(c, "nome")); return 1; }))));

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) -> dispatcher.register(
                literal("scava")
                        .executes(c -> { scava(16, 16, 100); return 1; })
                        .then(argument("lunghezza", IntegerArgumentType.integer(2, 64))
                                .then(argument("larghezza", IntegerArgumentType.integer(1, 64))
                                        .executes(c -> {
                                            scava(IntegerArgumentType.getInteger(c, "lunghezza"),
                                                    IntegerArgumentType.getInteger(c, "larghezza"), 100);
                                            return 1;
                                        })
                                        .then(argument("strati", IntegerArgumentType.integer(1, 200))
                                                .executes(c -> {
                                                    scava(IntegerArgumentType.getInteger(c, "lunghezza"),
                                                            IntegerArgumentType.getInteger(c, "larghezza"),
                                                            IntegerArgumentType.getInteger(c, "strati"));
                                                    return 1;
                                                }))))));

        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            while (menu.wasPressed()) {
                stop(client, "Riproduzione fermata");
                client.setScreen(new PatternScreen());
            }
            while (play.wasPressed()) togglePlay(client);
            playTick(client);
            Miner.tick(client);
        });
        ClientTickEvents.END_CLIENT_TICK.register(this::recordTick);
    }

    private static KeyBinding[] keys(GameOptions o) {
        return new KeyBinding[]{o.forwardKey, o.backKey, o.leftKey, o.rightKey,
                o.jumpKey, o.sneakKey, o.sprintKey, o.attackKey, o.useKey};
    }

    private void toggleRecording(String name) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (recording == null) {
            stop(client, "Riproduzione fermata");
            recording = new ArrayList<>();
            recordingName = name;
            startYaw = client.player.getYaw();
            message(client, "Registrazione avviata. Scrivi /pattern per finire.");
            return;
        }
        if (!recording.isEmpty()) {
            String finalName = name != null ? name : recordingName;
            if (finalName == null) {
                int n = 1;
                while (patterns.containsKey("Pattern " + n)) n++;
                finalName = "Pattern " + n;
            }
            patterns.put(finalName, recording);
            selected = finalName;
            save();
            message(client, "Salvato: " + finalName);
        }
        recording = null;
    }

    private void recordTick(MinecraftClient client) {
        ClientPlayerEntity player = client.player;
        if (player == null) { recording = null; return; }
        // Con chat o menu aperti non si registra
        if (recording == null || client.currentScreen != null) return;
        KeyBinding[] k = keys(client.options);
        int mask = 0;
        for (int i = 0; i < k.length; i++) if (k[i].isPressed()) mask |= 1 << i;
        recording.add(new Frame(mask, player.getYaw() - startYaw, player.getPitch(),
                player.getInventory().getSelectedSlot()));
        if (recording.size() >= 20 * 60 * 10) toggleRecording(null); // massimo 10 minuti
    }

    private void scava(int length, int width, int layers) {
        MinecraftClient client = MinecraftClient.getInstance();
        stop(client, "Riproduzione fermata");
        recording = null;
        Miner.start(client, length, width, layers);
    }

    private void togglePlay(MinecraftClient client) {
        if (Miner.active()) { Miner.stop(client, "Scavo fermato"); return; }
        if (playing != null) { stop(client, "Riproduzione fermata"); return; }
        if (recording != null) { message(client, "Finisci prima la registrazione"); return; }
        List<Frame> frames = patterns.get(selected);
        if (frames == null) { message(client, "Nessun pattern: premi M o usa /pattern"); return; }
        playing = frames;
        index = 0;
        startYaw = client.player.getYaw();
        message(client, "Avvio " + selected + " (K per fermare)");
    }

    private void playTick(MinecraftClient client) {
        if (playing == null) return;
        ClientPlayerEntity player = client.player;
        if (player == null) { stop(client, null); return; }
        if (player.hurtTime > 0 || !player.isAlive()) { stop(client, "Fermato: hai subito danni!"); return; }
        if (client.currentScreen != null) { release(client); return; } // in pausa
        Frame f = playing.get(index);
        KeyBinding[] k = keys(client.options);
        for (int i = 0; i < k.length; i++) k[i].setPressed((f.keys() & (1 << i)) != 0);
        player.setYaw(startYaw + f.yaw());
        player.setPitch(f.pitch());
        player.getInventory().setSelectedSlot(f.slot());
        index = (index + 1) % playing.size(); // ripete all'infinito
    }

    private void release(MinecraftClient client) {
        for (KeyBinding k : keys(client.options)) k.setPressed(false);
    }

    private void stop(MinecraftClient client, String text) {
        if (playing == null) return;
        playing = null;
        release(client);
        if (text != null) message(client, text);
    }

    private static void message(MinecraftClient client, String text) {
        if (client.player != null) client.player.sendMessage(Text.literal("[Tung] " + text), false);
    }

    static void save() {
        try {
            Files.writeString(FILE, GSON.toJson(patterns));
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private static void load() {
        try {
            if (!Files.exists(FILE)) return;
            Map<String, List<Frame>> data = GSON.fromJson(Files.readString(FILE),
                    new TypeToken<LinkedHashMap<String, List<Frame>>>() {}.getType());
            if (data != null) patterns.putAll(data);
            if (!patterns.isEmpty()) selected = patterns.keySet().iterator().next();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
