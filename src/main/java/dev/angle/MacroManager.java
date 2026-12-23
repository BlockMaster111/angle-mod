package dev.angle;

import com.google.gson.Gson;
import com.mojang.blaze3d.platform.InputConstants;
import dev.angle.mixin.KeyMappingAccessor;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/** Aufnehmen, Speichern und Abspielen von Eingaben. */
public final class MacroManager {
    public static final int MIN_SECONDS = 1, MAX_SECONDS = 60;
    /** Laenge neuer Aufnahmen in Sekunden (in der GUI einstellbar). */
    public static int seconds = 7;
    private static final int PLAY_DELAY_TICKS = 10;  // 0,5 s Vorlauf nach Schliessen der GUI

    public static KeyMapping recordKey;
    public static KeyMapping menuKey;
    /** false: Mausbewegung relativ zur aktuellen Blickrichtung; true: exakt dieselben Winkel wie bei der Aufnahme. */
    public static boolean absoluteLook = false;

    private static final Gson GSON = new Gson();

    private static int recordTicks;
    private static Macro recording;
    private static Macro playing;
    private static int index, delay;
    private static float yawOffset, pitchOffset;
    private static boolean skipHeldUse;   // nach einer Pause: gehaltenen Rechtsklick nicht wiederholen
    private static boolean physicalUse;   // haelt der Spieler selbst die Benutzen-Taste?

    private MacroManager() {}

    public static void init() {
        KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("angle", "macros"));
        recordKey = KeyMappingHelper.registerKeyMapping(
            new KeyMapping("key.angle.record", InputConstants.KEY_F6, category));
        menuKey = KeyMappingHelper.registerKeyMapping(
            new KeyMapping("key.angle.menu", InputConstants.KEY_F8, category));
        loadSettings();
    }

    // ---- Einstellungen speichern ----

    private static class Settings {
        int seconds = 7;
        boolean absoluteLook;
    }

    private static Path settingsFile() {
        return FabricLoader.getInstance().getGameDir().resolve("angle-recordings").resolve("settings.json");
    }

    private static void loadSettings() {
        if (!Files.exists(settingsFile())) return;
        try {
            Settings s = GSON.fromJson(Files.readString(settingsFile(), StandardCharsets.UTF_8), Settings.class);
            if (s == null) return;
            seconds = Mth.clamp(s.seconds, MIN_SECONDS, MAX_SECONDS);
            absoluteLook = s.absoluteLook;
        } catch (IOException | RuntimeException ignored) {
            // kaputte Datei: Standardwerte behalten
        }
    }

    public static void saveSettings() {
        Settings s = new Settings();
        s.seconds = seconds;
        s.absoluteLook = absoluteLook;
        try {
            Files.createDirectories(settingsFile().getParent());
            Files.writeString(settingsFile(), GSON.toJson(s), StandardCharsets.UTF_8);
        } catch (IOException ignored) {
        }
    }

    /** Alle Tasten, die aufgenommen werden. Reihenfolge nicht aendern (steckt in den gespeicherten Dateien)! */
    private static KeyMapping[] keys(Options o) {
        return new KeyMapping[] {
            o.keyUp, o.keyLeft, o.keyDown, o.keyRight, o.keyJump, o.keyShift, o.keySprint,
            o.keyUse, o.keyAttack, o.keySwapOffhand, o.keyDrop
        };
    }

    // ---- Tick ----

    public static void startTick(Minecraft mc) {
        boolean menuPressed = false, recordPressed = false;
        while (menuKey.consumeClick()) menuPressed = true;
        while (recordKey.consumeClick()) recordPressed = true;

        LocalPlayer p = mc.player;
        if (p == null) {
            recording = null;
            stopPlayback(mc);
            return;
        }
        if (mc.gui.screen() != null) {
            physicalUse = false;
            // Jedes Menue beendet die Aufnahme
            if (recording != null) finishRecording(mc);
            // Bei offenem Chat laeuft die Wiedergabe weiter (fuer Commands), andere Menues pausieren sie
            if (playing == null) return;
            if (mc.gui.screen() instanceof ChatScreen) {
                replay(mc, p);
            } else if (mc.gui.screen() instanceof DeathScreen) {
                stopPlayback(mc);
            } else if (index > 0) {
                pause(mc);
            }
            return;
        }
        if (menuPressed) {
            if (recording != null) finishRecording(mc);
            stopPlayback(mc);
            mc.gui.setScreen(new MacroScreen());
            return;
        }
        if (recordPressed) {
            if (recording != null) {
                finishRecording(mc);
            } else if (playing != null) {
                stopPlayback(mc);      // waehrend der Wiedergabe: nur stoppen
                overlay(mc, "Wiedergabe gestoppt");
            } else {
                AngleClient.stopRotation();
                recording = new Macro();
                recordTicks = seconds * 20;
                recording.created = System.currentTimeMillis();
                recording.name = "Aufnahme " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd.MM. HH:mm:ss"));
            }
        }

        if (recording != null) capture(mc, p);
        else if (playing != null) replay(mc, p);
    }

    public static void endTick(Minecraft mc) {
        if (recording == null || mc.player == null || recording.frames.isEmpty()) return;
        // Slot erst am Tick-Ende lesen: Zahlentasten werden erst waehrend des Ticks verarbeitet
        recording.frames.get(recording.frames.size() - 1).slot = mc.player.getInventory().getSelectedSlot();
        int n = recording.frames.size();
        if (n >= recordTicks) {
            finishRecording(mc);
        } else if (n % 2 == 0) {
            overlay(mc, String.format("● Aufnahme %.1f / %.1f s", n / 20.0, recordTicks / 20.0));
        }
    }

    private static void capture(Minecraft mc, LocalPlayer p) {
        KeyMapping[] keys = keys(mc.options);
        Macro.Frame f = new Macro.Frame();
        f.clicks = new int[keys.length];
        for (int i = 0; i < keys.length; i++) {
            if (keys[i].isDown()) f.held |= 1 << i;
            f.clicks[i] = ((KeyMappingAccessor) keys[i]).angle$getClickCount();
        }
        f.slot = p.getInventory().getSelectedSlot();
        f.yaw = p.getYRot();
        f.pitch = p.getXRot();
        recording.frames.add(f);
    }

    private static void finishRecording(Minecraft mc) {
        Macro m = recording;
        recording = null;
        if (m == null || m.frames.isEmpty()) return;
        try {
            Files.createDirectories(dir());
            m.file = dir().resolve("macro-" + m.created + ".json");
            write(m);
            overlay(mc, "Gespeichert: " + m.name);
        } catch (IOException e) {
            overlay(mc, "Speichern fehlgeschlagen: " + e.getMessage());
        }
    }

    // ---- Wiedergabe ----

    /** Haelt die Wiedergabe an (index bleibt stehen) und laesst alle abgespielten Tasten los. */
    private static void pause(Minecraft mc) {
        for (KeyMapping k : keys(mc.options)) {
            setDown(k, false);
            ((KeyMappingAccessor) k).angle$setClickCount(0);
        }
        // Sonst wuerde z. B. eine Kiste nach dem Schliessen sofort wieder geoeffnet
        skipHeldUse = true;
    }

    public static void play(Macro m) {
        if (m.frames.isEmpty()) return;
        stopPlayback(Minecraft.getInstance());
        AngleClient.stopRotation();
        recording = null;
        playing = m;
        index = 0;
        delay = PLAY_DELAY_TICKS;
        skipHeldUse = false;
    }

    private static void replay(Minecraft mc, LocalPlayer p) {
        if (delay > 0) {
            delay--;
            return;
        }
        if (index >= playing.frames.size()) {
            stopPlayback(mc);
            overlay(mc, "Wiedergabe beendet");
            return;
        }
        Macro.Frame f = playing.frames.get(index);
        if (index == 0) {
            yawOffset = absoluteLook ? 0 : p.getYRot() - f.yaw;
            pitchOffset = absoluteLook ? 0 : p.getXRot() - f.pitch;
        }
        p.setYRot(f.yaw + yawOffset);
        p.setXRot(Mth.clamp(f.pitch + pitchOffset, -90f, 90f));
        // Slot nur setzen, wenn er sich in der Aufnahme aendert: so bleiben deine eigenen Wechsel erhalten
        if (index == 0 || f.slot != playing.frames.get(index - 1).slot) {
            p.getInventory().setSelectedSlot(f.slot);
        }
        // Inventar bleibt gesperrt
        ((KeyMappingAccessor) mc.options.keyInventory).angle$setClickCount(0);
        boolean chatOpen = mc.gui.screen() != null;

        KeyMapping[] keys = keys(mc.options);
        for (int i = 0; i < keys.length; i++) {
            KeyMappingAccessor access = (KeyMappingAccessor) keys[i];
            boolean down = (f.held & (1 << i)) != 0;
            int clicks = f.clicks[i];
            if (keys[i] == mc.options.keyUse) {
                if (!down || f.clicks[i] > 0) skipHeldUse = false;
                if (skipHeldUse) down = false;
                // Rechtsklick: eigene Eingabe zusaetzlich zur Aufnahme zulassen
                down |= physicalUse;
                clicks += access.angle$getClickCount();
            }
            setDown(keys[i], down);
            // Bei offenem Chat verarbeitet das Spiel keine Klicks; nicht fuer spaeter ansammeln
            access.angle$setClickCount(chatOpen ? 0 : clicks);
        }
        if (index % 2 == 0) overlay(mc, "▶ " + playing.name + " (" + Component.keybind("key.angle.record").getString() + " = Stopp)");
        index++;
    }

    /** Wird jeden Frame aufgerufen: blendet die Kamera weich zwischen zwei Ticks. */
    public static void onFrame() {
        Minecraft mc = Minecraft.getInstance();
        if (playing == null || mc.player == null || index < 2) return;
        if (mc.gui.screen() != null && !(mc.gui.screen() instanceof ChatScreen)) return;
        Macro.Frame a = playing.frames.get(index - 2);
        Macro.Frame b = playing.frames.get(index - 1);
        float t = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        mc.player.setYRot(Mth.lerp(t, a.yaw, b.yaw) + yawOffset);
        mc.player.setXRot(Mth.clamp(Mth.lerp(t, a.pitch, b.pitch) + pitchOffset, -90f, 90f));
    }

    public static void stopPlayback(Minecraft mc) {
        if (playing == null) return;
        boolean started = index > 0;
        playing = null;
        index = 0;
        if (!started) return;
        for (KeyMapping k : keys(mc.options)) {
            setDown(k, false);
            ((KeyMappingAccessor) k).angle$setClickCount(0);
        }
        KeyMapping.setAll();   // wirklich gedrueckte Tasten wieder uebernehmen
        if (physicalUse) setDown(mc.options.keyUse, true);
    }

    /** true, sobald die Wiedergabe laeuft (nach dem kurzen Vorlauf): dann ist die Maus gesperrt. */
    public static boolean blocksLook() {
        return playing != null && index > 0;
    }

    /** Wird nur bei echten Tasten-/Mauseingaben aufgerufen (siehe KeyMappingMixin). */
    public static void onPhysicalInput(InputConstants.Key key, boolean down) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options != null && KeyMappingHelper.getBoundKeyOf(mc.options.keyUse).equals(key)) {
            physicalUse = down;
        }
    }

    /** Setzt den Zustand, auch wenn Schleichen/Sprinten auf "Umschalten" statt "Halten" steht. */
    private static void setDown(KeyMapping key, boolean down) {
        if (key.isDown() == down) return;
        key.setDown(down);
        if (key.isDown() != down) key.setDown(true);
    }

    private static void overlay(Minecraft mc, String text) {
        if (mc.player != null) mc.player.sendOverlayMessage(Component.literal(text));
    }

    // ---- Dateien ----

    private static Path dir() {
        return FabricLoader.getInstance().getGameDir().resolve("angle-recordings").resolve("macros");
    }

    private static void write(Macro m) throws IOException {
        Files.writeString(m.file, GSON.toJson(m), StandardCharsets.UTF_8);
    }

    public static List<Macro> loadAll() {
        List<Macro> list = new ArrayList<>();
        if (!Files.isDirectory(dir())) return list;
        try (Stream<Path> files = Files.list(dir())) {
            for (Path path : files.filter(f -> f.toString().endsWith(".json")).toList()) {
                try {
                    Macro m = GSON.fromJson(Files.readString(path, StandardCharsets.UTF_8), Macro.class);
                    if (m == null || m.frames == null || m.name == null) continue;
                    m.file = path;
                    list.add(m);
                } catch (IOException | RuntimeException ignored) {
                    // kaputte Datei ueberspringen
                }
            }
        } catch (IOException ignored) {
        }
        list.sort(Comparator.comparingLong((Macro m) -> m.created).reversed());
        return list;
    }

    /** Laedt nur neu, wenn noch nichts geladen ist (Objekte bleiben beim Neuaufbau der GUI gleich). */
    static List<Macro> loadAllKeeping(List<Macro> current) {
        return current != null ? current : loadAll();
    }

    public static void rename(Macro m, String name) {
        m.name = name;
        try { write(m); } catch (IOException e) { overlay(Minecraft.getInstance(), "Umbenennen fehlgeschlagen"); }
    }

    public static void delete(Macro m) {
        try { Files.deleteIfExists(m.file); } catch (IOException e) { overlay(Minecraft.getInstance(), "Loeschen fehlgeschlagen"); }
    }
}
