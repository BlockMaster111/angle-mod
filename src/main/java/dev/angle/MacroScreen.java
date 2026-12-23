package dev.angle;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

import java.util.List;

/** Liste der Aufnahmen: abspielen, umbenennen, loeschen; Hotkey und Blickmodus einstellen. */
public class MacroScreen extends Screen {
    private static final int ROW = 22;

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
        perPage = Math.max(1, (height - 110) / ROW);
        page = Math.min(page, pages() - 1);

        String keyName = waitingForKey ? "> Taste druecken <"
            : "Aufnahme-Taste: " + MacroManager.recordKey.getTranslatedKeyMessage().getString();
        add(keyName, left, 24, 153, () -> waitingForKey = true);
        add("Blick: " + (MacroManager.absoluteLook ? "exakte Winkel" : "relativ"), left + 157, 24, 153,
            () -> MacroManager.absoluteLook = !MacroManager.absoluteLook);

        nameBox = null;
        for (int i = 0; i < perPage && page * perPage + i < macros.size(); i++) {
            Macro m = macros.get(page * perPage + i);
            int y = 52 + i * ROW;
            if (m == renaming) {
                nameBox = new EditBox(font, left, y, 180, 20, Component.literal("Name"));
                nameBox.setMaxLength(40);
                nameBox.setValue(m.name);
                addRenderableWidget(nameBox);
                setInitialFocus(nameBox);
                add("Speichern", left + 184, y, 62, this::saveName);
                add("Abbrechen", left + 248, y, 62, () -> renaming = null);
                continue;
            }
            add("Play", left + 140, y, 40, () -> {
                onClose();
                MacroManager.play(m);
            });
            add("Umbenennen", left + 182, y, 70, () -> { renaming = m; confirmDelete = null; });
            add(m == confirmDelete ? "Sicher?" : "Loeschen", left + 254, y, 56, () -> {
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
        add("<", left, bottom, 40, () -> page = Math.max(0, page - 1));
        add("Fertig", width / 2 - 50, bottom, 100, this::onClose);
        add(">", left + 270, bottom, 40, () -> page = Math.min(pages() - 1, page + 1));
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
        super.extractRenderState(graphics, mouseX, mouseY, a);
        graphics.text(font, title.getString(), (width - font.width(title)) / 2, 8, 0xffffffff, true);
        int left = width / 2 - 155;
        if (macros.isEmpty()) {
            graphics.text(font, "Noch keine Aufnahmen. Im Spiel die Aufnahme-Taste druecken.", left, 56, 0xffaaaaaa, true);
        }
        for (int i = 0; i < perPage && page * perPage + i < macros.size(); i++) {
            Macro m = macros.get(page * perPage + i);
            if (m == renaming) continue;
            int y = 52 + i * ROW;
            graphics.text(font, font.plainSubstrByWidth(m.name, 108), left, y + 6, 0xffffffff, true);
            graphics.text(font, String.format("%.1fs", m.frames.size() / 20.0), left + 112, y + 6, 0xffaaaaaa, true);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
