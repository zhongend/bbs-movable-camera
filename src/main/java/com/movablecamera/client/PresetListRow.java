package com.movablecamera.client;

import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.utils.UILabel;
import mchorse.bbs_mod.ui.utils.UI;

/**
 * Two-line preset row shared by the browser and the manager: a title line and a compact summary
 * line, with an explicit selected highlight and warning accent. Updating selection changes
 * colors in place instead of rebuilding the scroll view.
 */
public class PresetListRow extends UIButton
{
    private static final int SELECTED_BG = 0x2b4b66;
    private static final int SELECTED_HOVER = 0x38607f;

    public final UILabel titleLabel;
    public final UILabel subLabel;
    public String entryId = "";

    private boolean rowSelected;
    private boolean warning;

    public PresetListRow(Runnable onClick)
    {
        super(IKey.EMPTY, (b) -> onClick.run());

        this.h(34);

        this.titleLabel = UI.label(IKey.EMPTY, 13, 0xffffff).labelAnchor(0F, 0.5F);
        this.titleLabel.relative(this).xy(9, 8).w(1F, -14).h(12);

        this.subLabel = UI.label(IKey.EMPTY, 11, 0xa9bccd).labelAnchor(0F, 0.5F);
        this.subLabel.relative(this).xy(9, 26).w(1F, -14).h(11);

        this.add(this.titleLabel, this.subLabel);
        this.setRow("", "", false, false);
    }

    public void setRow(String title, String subtitle, boolean selected, boolean hasWarning)
    {
        this.titleLabel.label = IKey.constant(title == null ? "" : title);
        this.subLabel.label = IKey.constant(subtitle == null ? "" : subtitle);
        this.rowSelected = selected;
        this.warning = hasWarning;

        this.custom = selected;
        this.customColor = SELECTED_BG;
        this.customHighlightColor = SELECTED_HOVER;
        this.subLabel.color(hasWarning ? 0xf0b36a : 0xa9bccd, false);
    }

    public boolean isRowSelected()
    {
        return this.rowSelected;
    }

    @Override
    protected void renderSkin(UIContext context)
    {
        super.renderSkin(context);

        if (this.rowSelected)
        {
            int accent = this.warning ? 0xf0a35a : 0x58c2ff;

            context.batcher.box(this.area.x, this.area.y, this.area.x + 3, this.area.ey(), accent);
        }
    }
}
