package com.movablecamera.client;

import com.movablecamera.preset.PresetDependencies;
import com.movablecamera.preset.PresetEntry;
import com.movablecamera.preset.PresetStore;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.ui.UIKeys;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.framework.elements.UIScrollView;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIPromptOverlayPanel;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIOverlay;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIOverlayPanel;
import mchorse.bbs_mod.ui.utils.ScrollDirection;
import mchorse.bbs_mod.ui.utils.UI;

import java.util.ArrayList;
import java.util.List;

/**
 * Preset dependency report with fix actions. Shown when importing or applying a preset whose
 * characters / forms / models / resources are incomplete:
 * <ul>
 *   <li><b>missing link</b> (model, texture, resource, unknown form type): "Rebind..." opens a
 *       prompt prefilled with the missing link and replaces the reference in the preset (for a
 *       resource referenced inside a model file, the model reference itself is replaced);</li>
 *   <li><b>broken character binding</b> (a camera or a binding switch points at a character slot
 *       that is not in the bundle): buttons for every bundled character slot re-point the binding;</li>
 *   <li>the optional "proceed" action lets the user continue importing/applying anyway.</li>
 * </ul>
 * Every fix is saved to the store immediately and the report is re-checked.
 */
public class UIDependencyOverlay extends UIOverlayPanel
{
    private final PresetEntry entry;
    private final PresetStore store;
    private final Runnable onProceed;
    private final Runnable onChanged;

    private final UIScrollView body;
    private final UIElement bottom;

    public UIDependencyOverlay(PresetEntry entry, PresetStore store, Runnable onProceed, Runnable onChanged)
    {
        super(MCKeys.DEP_TITLE);

        this.entry = entry;
        this.store = store;
        this.onProceed = onProceed;
        this.onChanged = onChanged;

        this.body = new UIScrollView(ScrollDirection.VERTICAL);
        this.body.relative(this.content).xy(8, 6).w(1F, -16).h(1F, -36);
        this.body.column(4).stretch().vertical().height(20);
        this.body.scroll.cancelScrolling();

        this.bottom = new UIElement();
        this.bottom.relative(this.content).x(8).y(1F, -26).w(1F, -16).h(20);

        this.content.add(this.body, this.bottom);

        this.rebuild();
    }

    private void rebuild()
    {
        this.body.removeAll();
        this.bottom.removeAll();

        PresetDependencies.Report report = PresetDependencies.analyze(this.entry);

        if (report.ok())
        {
            this.body.add(UI.label(MCKeys.DEP_OK, 20, 0x8fe0a0));
        }
        else
        {
            this.body.add(UI.label(IKey.constant(MCKeys.DEP_SUMMARY.get().replace("%s", String.valueOf(report.issues.size()))), 20, 0xffc070));

            for (PresetDependencies.Issue issue : report.issues)
            {
                this.addIssue(issue, report);
            }
        }

        UIButton close = new UIButton(UIKeys.GENERAL_CLOSE, (b) -> this.close());

        if (this.onProceed != null)
        {
            UIButton proceed = new UIButton(MCKeys.DEP_PROCEED, (b) ->
            {
                this.close();
                this.onProceed.run();
            });

            this.bottom.add(UI.row(close, proceed));
        }
        else
        {
            this.bottom.add(close.relative(this.bottom).w(1F).h(20));
        }

        this.body.resize();
        this.bottom.resize();
    }

    private void addIssue(PresetDependencies.Issue issue, PresetDependencies.Report report)
    {
        IKey line;

        if (PresetDependencies.KIND_BINDING.equals(issue.kind))
        {
            String where = issue.segmentIndex < 0
                ? "#" + (issue.cameraIndex + 1)
                : "#" + (issue.cameraIndex + 1) + "." + (issue.segmentIndex + 1);

            line = IKey.constant("[" + MCKeys.DEP_KIND_BINDING.get() + "] " + where + ": " + MCKeys.DEP_BIND_SLOT.get() + " " + issue.slot);
            this.body.add(UI.label(line, 20, 0xff9a9a));

            List<Integer> slots = PresetDependencies.validSlots(this.entry);
            List<UIButton> buttons = new ArrayList<>();

            for (int slot : slots)
            {
                String name = this.entry.characterLabel(slot);
                String label = MCKeys.DEP_BIND_SLOT.get() + " #" + slot + (name == null ? "" : " " + name);
                UIButton fix = new UIButton(IKey.constant(label), (b) -> this.rebind(issue.cameraIndex, issue.segmentIndex, slot));

                buttons.add(fix);
            }

            for (int i = 0; i < buttons.size(); i += 3)
            {
                List<UIButton> chunk = buttons.subList(i, Math.min(i + 3, buttons.size()));

                this.body.add(UI.row(chunk.toArray(new UIButton[0])));
            }

            return;
        }

        if (issue.link != null)
        {
            String kindLabel = this.kindLabel(issue.kind);
            String text = "[" + kindLabel + "] " + issue.link;

            if (issue.parent != null)
            {
                text += "   (" + MCKeys.DEP_FROM_MODEL.get() + " " + issue.parent + ")";
            }

            this.body.add(UI.label(IKey.constant(text), 20, 0xff9a9a));

            boolean replaceModel = issue.parent != null;
            UIButton fix = new UIButton(replaceModel ? MCKeys.DEP_REPLACE_MODEL : MCKeys.DEP_REPLACE, (b) -> this.openRebindPrompt(issue));

            this.body.add(fix);

            return;
        }

        /* Pure data problem: nothing to rebind, just show it. */
        this.body.add(UI.label(IKey.constant("[" + MCKeys.DEP_KIND_DATA.get() + "] " + (issue.detail == null ? "" : issue.detail)), 20, 0xff9a9a));
    }

    private String kindLabel(String kind)
    {
        if (PresetDependencies.KIND_MODEL.equals(kind))
        {
            return MCKeys.DEP_KIND_MODEL.get();
        }

        if (PresetDependencies.KIND_TEXTURE.equals(kind))
        {
            return MCKeys.DEP_KIND_TEXTURE.get();
        }

        if (PresetDependencies.KIND_RESOURCE.equals(kind))
        {
            return MCKeys.DEP_KIND_RESOURCE.get();
        }

        if (PresetDependencies.KIND_FORM.equals(kind))
        {
            return MCKeys.DEP_KIND_FORM.get();
        }

        return kind;
    }

    private void openRebindPrompt(PresetDependencies.Issue issue)
    {
        UIContext context = this.getContext();

        if (context == null)
        {
            return;
        }

        String target = issue.replaceTarget();

        if (target == null)
        {
            return;
        }

        IKey message = issue.parent != null
            ? IKey.constant(MCKeys.DEP_REBIND_MESSAGE_MODEL.get().replace("%s", issue.parent))
            : IKey.constant(MCKeys.DEP_REBIND_MESSAGE.get().replace("%s", target));

        UIPromptOverlayPanel prompt = new UIPromptOverlayPanel(MCKeys.DEP_REBIND_TITLE, message, (text) ->
        {
            String newLink = text == null ? "" : text.trim();

            if (newLink.isEmpty() || newLink.equals(target))
            {
                return;
            }

            int replaced = PresetDependencies.replaceLink(this.entry, target, newLink);

            if (replaced <= 0)
            {
                PresetUi.notify(this.getContext(), true, MCKeys.DEP_REBIND_INVALID.get());

                return;
            }

            if (this.store != null)
            {
                this.store.save(this.entry);
            }

            PresetUi.notify(this.getContext(), false, MCKeys.DEP_REBOUND.get());

            if (this.onChanged != null)
            {
                this.onChanged.run();
            }

            this.rebuild();
        });

        prompt.text.setText(target);
        prompt.text.textbox.moveCursorToEnd();

        UIOverlay.addOverlay(context, prompt, 320, 130);
    }

    private void rebind(int cameraIndex, int segmentIndex, int slot)
    {
        if (PresetDependencies.reassignBinding(this.entry, cameraIndex, segmentIndex, slot))
        {
            if (this.store != null)
            {
                this.store.save(this.entry);
            }

            PresetUi.notify(this.getContext(), false, MCKeys.DEP_REBOUND.get());

            if (this.onChanged != null)
            {
                this.onChanged.run();
            }

            this.rebuild();
        }
    }
}
