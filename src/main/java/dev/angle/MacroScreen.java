package dev.angle;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

import java.util.List;

/** Liste der Aufnahmen: abspielen, umbenennen, loeschen; Hotkey und Blickmodus einstellen. */
public class MacroScreen extends Screen {
    private static final int ROW = 29;
    private static final int LIST_TOP = 78;
    private static final int ACCENT = 0xff55ccff;

    private List<Macro> macros;
    private int page, perPage;
    private boolean waitingForKey;
    private Macro renaming, confirmDelete;
    private EditBox nameBox;

    public MacroScreen() {
        super(Component.literal("Angle - Aufnahmen"));
    }

    @Override
    protected void init() {
        macros = MacroManager.loadAllKeeping(macros);
        int left = width / 2 - 155;
        perPage = Math.max(1, (height - LIST_TOP - 40) / ROW);
        page = Math.max(0, Math.min(page, pages() - 1));

        String keyName = waitingForKey ? "> Taste drücken <"
            : "Taste: " + MacroManager.recordKey.getTranslatedKeyMessage().getString();
        add(keyName, left, 28, 153, () -> waitingForKey = true);
        add("Blick: " + (MacroManager.absoluteLook ? "exakte Winkel" : "relativ"), left + 157, 28, 153, () -> {
            MacroManager.absoluteLook = !MacroManager.absoluteLook;
            MacroManager.saveSettings();
        });
        addRenderableWidget(new LengthSlider(left, 52, 310));

        nameBox = null;
        for (int i = 0; i < perPage && page * perPage + i < macros.size(); i++) {
            Macro m = macros.get(page * perPage + i);
            int y = LIST_TOP + i * ROW + 3;
            if (m == renaming) {
                nameBox = new EditBox(font, left + 4, y, 174, 20, Component.literal("Name"));
                nameBox.setMaxLength(40);
                nameBox.setValue(m.name);
                addRenderableWidget(nameBox);
                setInitialFocus(nameBox);
                add("§aSpeichern", left + 182, y, 62, this::saveName);
                add("Abbrechen", left + 246, y, 62, () -> renaming = null);
                continue;
            }
            add("§a▶", left + 182, y, 24, () -> {
                onClose();
                MacroManager.play(m);
            });
            add("Umbenennen", left + 208, y, 74, () -> { renaming = m; confirmDelete = null; });
            add(m == confirmDelete ? "§c?!" : "§c✖", left + 284, y, 24, () -> {
                if (confirmDelete == m) {
                    MacroManager.delete(m);
                    macros = null;
                    confirmDelete = null;
                } else {
                    confirmDelete = m;
                }
            });
        }

        int bottom = height - 28;
        add("◀", left, bottom, 40, () -> page = Math.max(0, page - 1));
        add("Fertig", width / 2 - 50, bottom, 100, this::onClose);
        add("▶", left + 270, bottom, 40, () -> page = Math.min(pages() - 1, page + 1));
    }

    @Override
    public void removed() {
        MacroManager.saveSettings();
        super.removed();
    }

    /** Schieberegler fuer die Aufnahmelaenge. */
    private static class LengthSlider extends AbstractSliderButton {
        private static final int RANGE = MacroManager.MAX_SECONDS - MacroManager.MIN_SECONDS;

        LengthSlider(int x, int y, int w) {
            super(x, y, w, 20, Component.empty(), (MacroManager.seconds - MacroManager.MIN_SECONDS) / (double) RANGE);
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            setMessage(Component.literal("Aufnahmelänge: " + MacroManager.seconds + " s"));
        }

        @Override
        protected void applyValue() {
            MacroManager.seconds = MacroManager.MIN_SECONDS + (int) Math.round(value * RANGE);
        }
    }

    private void add(String label, int x, int y, int w, Runnable action) {
        addRenderableWidget(Button.builder(Component.literal(label), b -> {
            action.run();
            if (minecraft.gui.screen() == this) rebuildWidgets();
        }).bounds(x, y, w, 20).build());
    }

    private int pages() {
        return Math.max(1, (macros.size() + perPage - 1) / perPage);
    }

    private void saveName() {
        if (renaming != null && nameBox != null && !nameBox.getValue().isBlank()) {
            MacroManager.rename(renaming, nameBox.getValue().trim());
        }
        renaming = null;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (waitingForKey) {
            if (event.key() != InputConstants.KEY_ESCAPE) {
                MacroManager.recordKey.setKey(InputConstants.getKey(event));
                KeyMapping.resetMapping();
                minecraft.options.save();
            }
            waitingForKey = false;
            rebuildWidgets();
            return true;
        }
        if (renaming != null && event.key() == InputConstants.KEY_RETURN) {
            saveName();
            rebuildWidgets();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        int left = width / 2 - 155;

        // Hintergrund zuerst, damit die Buttons darueber liegen
        graphics.fill(left - 8, 4, left + 318, height - 4, 0xd0101018);
        graphics.fill(left - 8, 4, left + 318, 6, ACCENT);
        for (int i = 0; i < perPage && page * perPage + i < macros.size(); i++) {
            int y = LIST_TOP + i * ROW;
            boolean hover = mouseX >= left && mouseX < left + 310 && mouseY >= y && mouseY < y + ROW - 3;
            graphics.fill(left, y, left + 310, y + ROW - 3, hover ? 0x50ffffff : 0x28ffffff);
            graphics.fill(left, y, left + 2, y + ROW - 3, ACCENT);
        }

        super.extractRenderState(graphics, mouseX, mouseY, a);

        graphics.text(font, title.getString(), (width - font.width(title)) / 2, 13, ACCENT, true);
        if (macros.isEmpty()) {
            String hint = "Noch keine Aufnahmen. Drücke im Spiel die Aufnahme-Taste.";
            graphics.text(font, hint, (width - font.width(hint)) / 2, LIST_TOP + 12, 0xffaaaaaa, true);
        }
        for (int i = 0; i < perPage && page * perPage + i < macros.size(); i++) {
            Macro m = macros.get(page * perPage + i);
            if (m == renaming) continue;
            int y = LIST_TOP + i * ROW;
            graphics.text(font, font.plainSubstrByWidth(m.name, 170), left + 8, y + 4, 0xffffffff, true);
            graphics.text(font, String.format("%.1f s", m.frames.size() / 20.0), left + 8, y + 15, 0xff8888aa, true);
        }
        String pageText = "Seite " + (page + 1) + " / " + pages();
        graphics.text(font, pageText, (width - font.width(pageText)) / 2, height - 39, 0xff8888aa, true);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
