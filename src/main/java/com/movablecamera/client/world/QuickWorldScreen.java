package com.movablecamera.client.world;

import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.world.WorldIcon;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

import static com.movablecamera.client.world.WorldSwitchScreen.text;

/** The hold menu only uses previews from verified resident sessions. Never scan saves on this path. */
final class QuickWorldScreen extends Screen
{
    private final WorldSwitcher worlds;
    private final List<Tile> tiles = new ArrayList<>();
    private List<WorldJob> ready;
    private int page;
    private int pages;
    private int top;
    private int bottom;
    private boolean released;

    QuickWorldScreen(WorldSwitcher worlds)
    {
        super(text("quick_title"));
        this.worlds = worlds;
    }

    @Override
    protected void init()
    {
        this.releaseIcons();
        this.ready = this.worlds.readyJobs();
        int columns = Math.max(1, Math.min(5, (this.width - 20) / 100));
        int rows = Math.max(1, Math.min(2, (this.height - 72) / 78));
        int capacity = rows * columns;
        this.pages = Math.max(1, (this.ready.size() + capacity - 1) / capacity);
        this.page = Math.min(this.page, this.pages - 1);
        int start = this.page * capacity;
        int count = Math.min(capacity, this.ready.size() - start);
        int height = Math.max(1, (count + columns - 1) / columns) * 78;
        this.top = (this.height - height) / 2;
        this.bottom = this.top + height;
        for (int index = 0; index < count; index++)
        {
            int row = index / columns;
            int inRow = Math.min(columns, count - row * columns);
            int x = (this.width - inRow * 100) / 2 + (index % columns) * 100 + 2;
            Tile tile = new Tile(this.ready.get(start + index), x, this.top + row * 78);
            this.tiles.add(this.addDrawableChild(tile));
        }
    }

    private void releaseIcons()
    {
        for (Tile tile : this.tiles) tile.icon.close();
        this.tiles.clear();
    }

    @Override
    public void removed()
    {
        this.releaseIcons();
    }

    @Override
    public boolean mouseScrolled(double x, double y, double amount)
    {
        if (this.pages < 2 || amount == 0 || !this.worlds.canSwitch()) return false;
        this.page = Math.floorMod(this.page + (amount > 0 ? -1 : 1), this.pages);
        this.clearAndInit();
        return true;
    }

    @Override
    public boolean shouldCloseOnEsc()
    {
        return this.worlds.phase == WorldSwitcher.Phase.IDLE;
    }

    private void release()
    {
        this.released = true;
        if (this.shouldCloseOnEsc()) this.close();
    }

    @Override
    public boolean keyReleased(int code, int scan, int modifiers)
    {
        if (!this.worlds.quickKey.matchesKey(code, scan)) return super.keyReleased(code, scan, modifiers);
        this.release();
        return true;
    }

    @Override
    public boolean mouseReleased(double x, double y, int button)
    {
        if (!this.worlds.quickKey.matchesMouse(button)) return super.mouseReleased(x, y, button);
        this.release();
        return true;
    }

    @Override
    public void tick()
    {
        // Opening a Screen clears KeyBinding.isPressed(). Check the physical key instead.
        var key = KeyBindingHelper.getBoundKeyOf(this.worlds.quickKey);
        long window = this.client.getWindow().getHandle();
        if (this.released || !this.client.isWindowFocused()
            || key.getCategory() == InputUtil.Type.KEYSYM && !InputUtil.isKeyPressed(window, key.getCode())
            || key.getCategory() == InputUtil.Type.MOUSE && GLFW.glfwGetMouseButton(window, key.getCode()) == GLFW.GLFW_RELEASE)
        {
            this.release();
            return;
        }
        if (!this.ready.equals(this.worlds.readyJobs())) this.clearAndInit();
        for (Tile tile : this.tiles) tile.active = this.worlds.canSwitch();
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta)
    {
        this.renderBackground(context);
        int center = this.width / 2;
        context.drawCenteredTextWithShadow(this.textRenderer, this.title, center, this.top - 18, 0xFFFFFF);
        if (this.ready.isEmpty())
            context.drawCenteredTextWithShadow(this.textRenderer, text("quick_empty"), center, this.height / 2 - 5, 0xCCCCCC);
        Text hint = this.pages > 1 ? text("quick_page", this.page + 1, this.pages) : text("quick_hint");
        if (this.worlds.showSaving()) hint = this.worlds.savingMessage();
        if (this.worlds.error != null) hint = this.worlds.error;
        context.drawCenteredTextWithShadow(this.textRenderer, hint, center, this.bottom + 8, this.worlds.error == null ? 0xCDCDCD : 0xFF8B80);
        super.render(context, mouseX, mouseY, delta);
    }

    private final class Tile extends ButtonWidget
    {
        private final WorldIcon icon;
        private final WorldProtection.Entry entry;

        Tile(WorldJob job, int x, int y)
        {
            super(x, y, 96, 73, Text.literal(job.id), button -> worlds.swap(client, job.id), DEFAULT_NARRATION_SUPPLIER);
            this.entry = job.preview;
            this.icon = WorldSwitchScreen.loadIcon(client, this.entry);
        }

        @Override
        protected void renderButton(DrawContext context, int mouseX, int mouseY, float delta)
        {
            int x = this.getX();
            int y = this.getY();
            int center = x + 48;
            boolean hover = this.active && this.isSelected();
            context.fill(x, y, x + 96, y + 73, hover ? 0xFF9CEDBE : 0xFF737C7D);
            context.fill(x + 1, y + 1, x + 95, y + 72, hover ? 0xFF224637 : 0xFA171A1C);
            context.drawTexture(this.icon.getTextureId(), center - 18, y + 6, 0, 0, 36, 36, 36, 36);
            WorldKey key = worlds.selections.hotkeys().get(this.entry.id());
            if (key != null)
            {
                String label = textRenderer.trimToWidth(key.label(), 84);
                context.fill(x + 3, y + 3, x + 9 + textRenderer.getWidth(label), y + 16, 0xED15191C);
                context.drawTextWithShadow(textRenderer, label, x + 6, y + 5, 0xFFE28E);
            }
            String name = this.entry.name().isBlank() ? this.entry.id() : this.entry.name();
            context.drawCenteredTextWithShadow(textRenderer, textRenderer.trimToWidth(name, 88), center, y + 46, 0xFFFFFF);
            String sub = name.equals(this.entry.id()) ? text("state.ready").getString() : this.entry.id();
            context.drawCenteredTextWithShadow(textRenderer, textRenderer.trimToWidth(sub, 88), center, y + 59, 0xA0DAB1);
            if (hover && textRenderer.getWidth(this.entry.id()) > 88) QuickWorldScreen.this.setTooltip(Text.literal(this.entry.id()));
        }
    }
}
