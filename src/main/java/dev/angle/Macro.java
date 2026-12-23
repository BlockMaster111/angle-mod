package dev.angle;

import java.util.ArrayList;
import java.util.List;

/** Eine gespeicherte Aufnahme: ein Eintrag pro Tick (20 pro Sekunde). */
public class Macro {
    public String name;
    public long created;
    public List<Frame> frames = new ArrayList<>();
    public transient java.nio.file.Path file;

    public static class Frame {
        public int held;       // Bitmaske: welche Tasten sind gedrueckt
        public int[] clicks;   // Anzahl neuer Klicks je Taste
        public int slot;       // Hotbar-Slot 0..8
        public float yaw, pitch;
    }
}
