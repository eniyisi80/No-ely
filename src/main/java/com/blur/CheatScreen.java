package com.blur;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

public class CheatScreen extends Screen {
    static final int W = 240;
    Config.Module listening;
    int dragging = -1;

    public CheatScreen() { super(Text.literal("Blur")); }

    int px() { return width / 2 - W / 2; }
    int py() { return height / 2 - 100; }
    int rowY(int i) { return py() + 22 + i * 24; }
    int sliderY(int i) { return py() + 22 + 4 * 24 + 16 + i * 30; }

    @Override public boolean shouldPause() { return false; }

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        int x = px();
        c.fill(x - 8, py() - 8, x + W + 8, py() + 215, 0xCC101018);
        c.drawTextWithShadow(textRenderer, "BLUR", x, py() + 2, 0xFFFFFFFF);
        for (int i = 0; i < Config.MODULES.length; i++) {
            Config.Module m = Config.MODULES[i];
            int y = rowY(i);
            c.fill(x, y, x + W, y + 20, m.enabled ? 0xFF2E7D32 : 0xFF444444);
            c.drawTextWithShadow(textRenderer, m.name, x + 6, y + 6, 0xFFFFFFFF);
            String k = listening == m ? "..." : (m.key < 0 ? "-" : InputUtil.Type.KEYSYM.createFromCode(m.key).getLocalizedText().getString());
            c.drawTextWithShadow(textRenderer, "[" + k + "]", x + W - 8 - textRenderer.getWidth("[" + k + "]"), y + 6, 0xFFDDDDDD);
        }
        slider(c, 0, "Aim Speed", Config.aimSpeed);
        slider(c, 1, "Swap Speed", Config.swapSpeed);
        c.drawTextWithShadow(textRenderer, "Orta tik + tus = bind  (ESC = sil)", x, py() + 200, 0xFFAAAAAA);
    }

    void slider(DrawContext c, int i, String name, int v) {
        int x = px(), y = sliderY(i);
        c.drawTextWithShadow(textRenderer, name + ": " + v, x, y - 11, 0xFFFFFFFF);
        c.fill(x, y, x + W, y + 10, 0xFF444444);
        c.fill(x, y, x + (int) (W * (v - 1) / 99.0), y + 10, 0xFF1E88E5);
    }

    void setSlider(int i, double mx) {
        double t = Math.max(0, Math.min(1, (mx - px()) / W));
        int v = 1 + (int) Math.round(t * 99);
        if (i == 0) Config.aimSpeed = v; else Config.swapSpeed = v;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int btn) {
        if (listening != null) { listening = null; return true; }
        int x = px();
        for (int i = 0; i < Config.MODULES.length; i++) {
            int y = rowY(i);
            if (mx >= x && mx <= x + W && my >= y && my <= y + 20) {
                if (btn == 0) { Config.MODULES[i].enabled = !Config.MODULES[i].enabled; Config.save(); }
                else if (btn == 2) listening = Config.MODULES[i];
                return true;
            }
        }
        if (btn == 0) {
            for (int i = 0; i < 2; i++) {
                int y = sliderY(i);
                if (mx >= x && mx <= x + W && my >= y && my <= y + 10) { dragging = i; setSlider(i, mx); return true; }
            }
        }
        return super.mouseClicked(mx, my, btn);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int btn, double dx, double dy) {
        if (dragging >= 0) { setSlider(dragging, mx); return true; }
        return super.mouseDragged(mx, my, btn, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int btn) {
        if (dragging >= 0) { dragging = -1; Config.save(); }
        return super.mouseReleased(mx, my, btn);
    }

    @Override
    public boolean keyPressed(int key, int sc, int mods) {
        if (listening != null) {
            listening.key = key == GLFW.GLFW_KEY_ESCAPE ? -1 : key;
            listening = null;
            Config.save();
            return true;
        }
        return super.keyPressed(key, sc, mods);
    }

    @Override public void removed() { Config.save(); }
}
