package it.patternmod;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;

public class PatternScreen extends Screen {
    private int page;

    public PatternScreen() {
        super(Text.literal("Scegli un pattern"));
    }

    @Override
    protected void init() {
        List<String> names = new ArrayList<>(PatternMod.patterns.keySet());
        int perPage = Math.max(1, (height - 80) / 24);
        int pages = Math.max(1, (names.size() + perPage - 1) / perPage);
        page = Math.min(page, pages - 1);
        int y = 40;
        for (int i = page * perPage; i < Math.min(names.size(), (page + 1) * perPage); i++) {
            String name = names.get(i);
            String label = (name.equals(PatternMod.selected) ? "> " : "") + name;
            addDrawableChild(ButtonWidget.builder(Text.literal(label), b -> {
                PatternMod.selected = name;
                close();
            }).dimensions(width / 2 - 110, y, 190, 20).build());
            addDrawableChild(ButtonWidget.builder(Text.literal("X"), b -> {
                PatternMod.patterns.remove(name);
                if (name.equals(PatternMod.selected)) PatternMod.selected = null;
                PatternMod.save();
                clearAndInit();
            }).dimensions(width / 2 + 90, y, 20, 20).build());
            y += 24;
        }
        if (pages > 1) {
            addDrawableChild(ButtonWidget.builder(Text.literal("Altra pagina"), b -> {
                page = (page + 1) % pages;
                clearAndInit();
            }).dimensions(width / 2 - 60, height - 30, 120, 20).build());
        }
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        context.drawCenteredTextWithShadow(textRenderer, title, width / 2, 18, 0xFFFFFFFF);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
