package com.movablecamera.preset;

import mchorse.bbs_mod.BBSMod;
import mchorse.bbs_mod.data.DataToString;
import mchorse.bbs_mod.data.types.BaseType;
import mchorse.bbs_mod.data.types.ListType;
import mchorse.bbs_mod.data.types.MapType;
import mchorse.bbs_mod.resources.AssetProvider;
import mchorse.bbs_mod.resources.Link;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Dependency analysis for presets: before a character/character-camera preset is imported or
 * applied, check that its <b>character data</b>, <b>forms</b> and the <b>resources they reference</b>
 * (models, textures, sounds, videos, ...) actually exist, that binding slots point at bundled
 * characters, and report everything missing as structured issues with a fix path.
 *
 * <p>The analysis itself is pure data-tree walking: the resource existence test and the text
 * reader are injected ({@link #analyze(PresetEntry, Predicate, Function, Predicate)}) so the logic
 * can be unit-tested without a running game. {@link #analyze(PresetEntry)} wires them to BBS's
 * {@link AssetProvider} and form registry.</p>
 *
 * <p>Rebinding: a missing link that appears literally inside the payload (a model field, a texture
 * field, ...) is fixed by {@link #replaceLink} which replaces matching strings inside character form data. A
 * missing resource that is only referenced <i>inside</i> a model file cannot be changed in the
 * preset; the fix offered there is replacing the parent model reference instead (see
 * {@link Issue#parent}). Broken character bindings are fixed by {@link #reassignBinding} which
 * points the camera (or one of its binding switches) at another bundled slot.</p>
 */
public final class PresetDependencies
{
    public static final String KIND_MODEL = "model";
    public static final String KIND_TEXTURE = "texture";
    public static final String KIND_RESOURCE = "resource";
    public static final String KIND_FORM = "form";
    public static final String KIND_BINDING = "binding";
    public static final String KIND_DATA = "data";

    private static final Set<String> LINK_EXTENSIONS = new HashSet<>(Arrays.asList(
        "json", "png", "jpg", "jpeg", "ogg", "mp3", "wav", "bbsmodel", "vox", "mp4", "webm", "gif",
        "tga", "webp", "txt", "obj", "mcmeta", "glb", "gltf", "fbx", "zip", "ttf", "otf"
    ));

    private static final Set<String> IMAGE_EXTENSIONS = new HashSet<>(Arrays.asList(
        "png", "jpg", "jpeg", "gif", "tga", "webp"
    ));

    private static final Set<String> NON_LINK_KEYS = new HashSet<>(Arrays.asList(
        "name", "label", "title", "description", "category"
    ));

    private PresetDependencies()
    {}

    /* ------------------------------------------------------------ report model */

    public static final class Issue
    {
        public final String kind;
        /** Missing link (or the unknown form type for {@link #KIND_FORM}). */
        public final String link;
        /** Model link that references a missing resource; null when the link is in the payload itself. */
        public final String parent;
        public final String detail;
        /** Binding issues only: camera index and switch index (-1 = base binding) inside the clip. */
        public final int cameraIndex;
        public final int segmentIndex;
        public final int slot;

        Issue(String kind, String link, String parent, String detail, int cameraIndex, int segmentIndex, int slot)
        {
            this.kind = kind;
            this.link = link;
            this.parent = parent;
            this.detail = detail;
            this.cameraIndex = cameraIndex;
            this.segmentIndex = segmentIndex;
            this.slot = slot;
        }

        /** The link that should be replaced to resolve this issue, or null when not a link issue. */
        public String replaceTarget()
        {
            if (link == null)
            {
                return null;
            }

            return parent != null ? parent : link;
        }

        public String key()
        {
            return kind + "|" + link + "|" + parent + "|" + cameraIndex + "|" + segmentIndex;
        }
    }

    public static final class Report
    {
        public final List<Issue> issues = new ArrayList<>();
        private final Set<String> seen = new LinkedHashSet<>();

        void add(Issue issue)
        {
            if (this.seen.add(issue.key()))
            {
                this.issues.add(issue);
            }
        }

        public boolean ok()
        {
            return this.issues.isEmpty();
        }

        /**
         * Whether forcing past the report is safe. Structural data errors and broken slot bindings
         * can crash apply or write wrong data, so only pure resource/link issues may be skipped.
         */
        /** True when structural data errors or broken slot bindings forbid forcing proceed (state C). */
        public boolean hasBlockingIssues()
        {
            for (Issue issue : this.issues)
            {
                if (KIND_DATA.equals(issue.kind) || KIND_BINDING.equals(issue.kind))
                {
                    return true;
                }
            }

            return false;
        }

        /** State B: issues exist, but none of them are structural or binding errors. */
        public boolean hasOnlyIgnorableIssues()
        {
            return !this.ok() && !this.hasBlockingIssues();
        }

        /**
         * State A ({@link #ok()}) and state B ({@link #hasOnlyIgnorableIssues()}) both allow proceeding
         * (state B still requires explicit user confirmation in the UI); only state C is blocked.
         */
        public boolean allowProceed()
        {
            return !this.hasBlockingIssues();
        }

        /** Issues that carry a replaceable link (model / texture / resource / unknown form type). */
        public List<Issue> links()
        {
            List<Issue> out = new ArrayList<>();

            for (Issue issue : this.issues)
            {
                if (issue.link != null)
                {
                    out.add(issue);
                }
            }

            return out;
        }

        public List<Issue> bindings()
        {
            List<Issue> out = new ArrayList<>();

            for (Issue issue : this.issues)
            {
                if (KIND_BINDING.equals(issue.kind))
                {
                    out.add(issue);
                }
            }

            return out;
        }
    }

    /* ------------------------------------------------------------ analysis */

    /** Analyzes a preset against the live game assets and form registry. */
    public static Report analyze(PresetEntry entry)
    {
        return analyze(entry, PresetDependencies::assetExists, PresetDependencies::readAssetText, PresetDependencies::formTypeKnown);
    }

    /**
     * Pure analysis entry point.
     *
     * @param exists        whether a resource link exists in the available asset sources
     * @param textReader    reads a text resource (model JSON) for nested link scanning; may be null
     * @param formTypeKnown whether a serialized form type id (e.g. {@code bbs:model}) is registered;
     *                      may be null to skip the check
     */
    public static Report analyze(PresetEntry entry, Predicate<Link> exists, Function<Link, String> textReader, Predicate<String> formTypeKnown)
    {
        Report report = new Report();

        if (entry == null || entry.payload == null)
        {
            report.add(new Issue(KIND_DATA, null, null, "The preset has no payload.", -1, -1, -1));

            return report;
        }

        MapType payload = entry.payload;

        if (!PresetStructure.isValidShape(entry.kind, payload))
        {
            report.add(new Issue(KIND_DATA, null, null, "Contradictory or invalid preset structure for kind "
                + (entry.kind == null ? "null" : entry.kind.id) + ".", -1, -1, -1));

            return report;
        }

        if (entry.kind == PresetKind.CAMERA)
        {
            return report;
        }

        /* Scene / character preset. */

        ListType replays = payload.getList("replays");
        ListType cameras = payload.getList("cameras");
        Set<String> checkedLinks = new LinkedHashSet<>();

        for (int i = 0; i < replays.size(); i++)
        {
            BaseType replayType = replays.get(i);

            if (!replayType.isMap())
            {
                report.add(new Issue(KIND_DATA, null, null, "Character #" + i + " is not a valid replay record.", -1, -1, -1));

                continue;
            }

            MapType replay = replayType.asMap();
            BaseType form = replay.get("form");

            if (form == null || !form.isMap())
            {
                report.add(new Issue(KIND_DATA, null, null, "Character #" + i + " has no form data.", -1, -1, -1));

                continue;
            }

            MapType formMap = form.asMap();
            List<MapType> forms = new ArrayList<>();
            Set<MapType> visitedForms = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());

            collectFormTree(formMap, forms, visitedForms, 0);

            for (MapType formNode : forms)
            {
                String typeId = formTypeId(formNode);

                if (typeId.isEmpty())
                {
                    report.add(new Issue(KIND_FORM, "", null, "Character #" + i + " has a form without a type.", -1, -1, -1));
                }
                else if (formTypeKnown != null && !formTypeKnown.test(typeId))
                {
                    report.add(new Issue(KIND_FORM, typeId, null, "Character #" + i + " uses a form type that is not installed.", -1, -1, -1));
                }
            }

            Set<String> links = new LinkedHashSet<>();

            collectLinks(formMap, links);

            for (String linkString : links)
            {
                analyzeLink(linkString, "Character #" + i, null, exists, textReader, report, checkedLinks, 0);
            }
        }

        /* Binding slots of every camera layer: base binding + binding switches. */
        int replayCount = replays.size();

        for (int ci = 0; ci < cameras.size(); ci++)
        {
            BaseType cameraType = cameras.get(ci);

            if (!cameraType.isMap() || !cameraType.asMap().has("clip", BaseType.TYPE_MAP))
            {
                report.add(new Issue(KIND_DATA, null, null, "Camera #" + ci + " is not a valid camera layer record.", -1, -1, -1));

                continue;
            }

            MapType cameraEntry = cameraType.asMap();
            MapType clip = cameraEntry.getMap("clip");

            if (clip.getInt("anchor_mode", MovableCameraClipConst.WORLD) == MovableCameraClipConst.ENTITY)
            {
                int bind = cameraEntry.getInt("bind", -1);

                if (bind < 0 || bind >= replayCount)
                {
                    report.add(new Issue(KIND_BINDING, null, null, "Camera #" + ci + " base binding points at missing character slot " + bind + ".", ci, -1, bind));
                }
            }

            if (clip.has("segments", BaseType.TYPE_LIST))
            {
                ListType segments = clip.getList("segments");

                for (int si = 0; si < segments.size(); si++)
                {
                    if (!segments.get(si).isMap())
                    {
                        continue;
                    }

                    MapType segment = segments.get(si).asMap();

                    if (segment.getInt("mode", MovableCameraClipConst.ENTITY) == MovableCameraClipConst.ENTITY)
                    {
                        int slot = segment.getInt("slot", -1);

                        if (slot < 0 || slot >= replayCount)
                        {
                            report.add(new Issue(KIND_BINDING, null, null, "Camera #" + ci + " binding switch #" + si + " points at missing character slot " + slot + ".", ci, si, slot));
                        }
                    }
                }
            }
        }

        return report;
    }

    /** Form type id: non-empty string "id" wins, otherwise fallback to legacy "type". */
    static String formTypeId(MapType form)
    {
        String id = stringField(form, "id");

        return id.isEmpty() ? stringField(form, "type") : id;
    }

    private static String stringField(MapType map, String key)
    {
        BaseType value = map.get(key);

        return value != null && value.isString() ? value.asString().trim() : "";
    }

    /**
     * Collects this form and nested child forms (body part "form" fields, parts / body_parts /
     * legacy bodyParts.parts lists). Never treats a part descriptor's stable id as a form type.
     */
    private static void collectFormTree(MapType form, List<MapType> out, Set<MapType> visited, int depth)
    {
        if (form == null || depth > 32 || !visited.add(form))
        {
            return;
        }

        out.add(form);

        if (form.has("form", BaseType.TYPE_MAP))
        {
            collectFormTree(form.getMap("form"), out, visited, depth + 1);
        }

        collectPartForms(form.get("parts"), false, out, visited, depth);
        collectPartForms(form.get("body_parts"), true, out, visited, depth);
        collectPartForms(form.get("bodyParts"), false, out, visited, depth);
    }

    private static void collectPartForms(BaseType node, boolean allowBare, List<MapType> out, Set<MapType> visited, int depth)
    {
        if (node == null || depth > 32)
        {
            return;
        }

        if (node.isList())
        {
            for (BaseType item : node.asList())
            {
                if (!item.isMap())
                {
                    continue;
                }

                MapType part = item.asMap();

                if (part.has("form", BaseType.TYPE_MAP))
                {
                    collectFormTree(part.getMap("form"), out, visited, depth + 1);
                }
                else if (allowBare && looksLikeFormMap(part))
                {
                    collectFormTree(part, out, visited, depth + 1);
                }
            }
        }
        else if (node.isMap())
        {
            MapType map = node.asMap();

            if (map.has("parts", BaseType.TYPE_LIST))
            {
                collectPartForms(map.get("parts"), allowBare, out, visited, depth);
            }
            else
            {
                for (BaseType value : map.elements.values())
                {
                    if (value != null && value.isMap() && looksLikeFormMap(value.asMap()))
                    {
                        collectFormTree(value.asMap(), out, visited, depth + 1);
                    }
                }
            }
        }
    }

    private static boolean looksLikeFormMap(MapType map)
    {
        if (map.has("keyframes") || (map.has("bone") && map.has("transform")))
        {
            return false;
        }

        String id = stringField(map, "id");

        return !stringField(map, "type").isEmpty() || id.contains(":");
    }

    private static void analyzeLink(String linkString, String source, String parentModel, Predicate<Link> exists, Function<Link, String> textReader, Report report, Set<String> checkedLinks, int depth)
    {
        if (!looksLikeLink(linkString))
        {
            return;
        }

        Link link = Link.create(linkString);

        if (Link.COLOR.equals(link.source))
        {
            return;
        }

        String cacheKey = (parentModel == null ? "" : parentModel + "->") + linkString;

        if (!checkedLinks.add(cacheKey))
        {
            return;
        }

        if (exists.test(link))
        {
            /* Existing model JSON: scan the links it references (textures, ...) one level deep. */
            if (parentModel == null && depth == 0 && textReader != null && linkString.toLowerCase(Locale.ROOT).endsWith(".json"))
            {
                String text = textReader.apply(link);

                if (text != null && !text.isEmpty())
                {
                    try
                    {
                        BaseType parsed = DataToString.fromString(text);

                        if (parsed != null)
                        {
                            Set<String> nested = new LinkedHashSet<>();

                            collectLinks(parsed, nested);

                            for (String inner : nested)
                            {
                                analyzeLink(inner, source, linkString, exists, textReader, report, checkedLinks, depth + 1);
                            }
                        }
                    }
                    catch (Exception ignored)
                    {
                        /* Not a parseable model JSON text: nothing to inspect. */
                    }
                }
            }

            return;
        }

        /* Missing. Classify it. */
        String kind;

        if (linkString.toLowerCase(Locale.ROOT).endsWith(".json") && parentModel == null)
        {
            kind = KIND_MODEL;
        }
        else
        {
            String ext = extension(linkString);
            kind = IMAGE_EXTENSIONS.contains(ext) ? KIND_TEXTURE : KIND_RESOURCE;
        }

        String detail = parentModel == null
            ? source + " references a missing resource: " + linkString
            : source + " uses model " + parentModel + " which references a missing resource: " + linkString;

        report.add(new Issue(kind, linkString, parentModel, detail, -1, -1, -1));
    }

    /** Collects link-looking strings anywhere inside a data subtree. */
    public static void collectLinks(BaseType node, Set<String> out)
    {
        if (node == null)
        {
            return;
        }

        if (node.isString())
        {
            String value = node.asString();

            if (looksLikeLink(value))
            {
                out.add(value);
            }

            return;
        }

        if (node.isMap())
        {
            for (BaseType value : node.asMap().elements.values())
            {
                collectLinks(value, out);
            }

            return;
        }

        if (node.isList())
        {
            for (BaseType value : node.asList())
            {
                collectLinks(value, out);
            }
        }
    }

    /** Heuristic for resource links inside serialized form data: {@code source:path.ext}. */
    public static boolean looksLikeLink(String value)
    {
        if (value == null || value.length() < 4 || value.length() > 400)
        {
            return false;
        }

        int colon = value.indexOf(':');

        if (colon <= 0 || colon >= value.length() - 1 || value.indexOf(' ') >= 0 || value.indexOf('\n') >= 0)
        {
            return false;
        }

        String namespace = value.substring(0, colon);

        for (int i = 0; i < namespace.length(); i++)
        {
            char c = namespace.charAt(i);

            if (!((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '-' || c == '.'))
            {
                return false;
            }
        }

        String ext = extension(value);

        return !ext.isEmpty() && LINK_EXTENSIONS.contains(ext);
    }

    private static String extension(String value)
    {
        int dot = value.lastIndexOf('.');

        if (dot < 0 || dot == value.length() - 1)
        {
            return "";
        }

        String ext = value.substring(dot + 1).toLowerCase(Locale.ROOT);

        for (int i = 0; i < ext.length(); i++)
        {
            char c = ext.charAt(i);

            if (!((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')))
            {
                return "";
            }
        }

        return ext;
    }

    /* ------------------------------------------------------------ fixes */

    /**
     * Replaces string values equal to {@code oldLink} with {@code newLink} inside replays' form data
     * (including nested child forms). Names, titles and labels are never modified. Returns the number
     * of replaced occurrences.
     */
    public static int replaceLink(PresetEntry entry, String oldLink, String newLink)
    {
        if (entry == null || entry.payload == null || oldLink == null || oldLink.isEmpty() || newLink == null || newLink.isEmpty())
        {
            return 0;
        }

        if (!entry.payload.has("replays", BaseType.TYPE_LIST))
        {
            return 0;
        }

        /* Resource links only live in form data: never touch preset names, clip titles or labels. */
        int count = 0;

        for (BaseType replayType : entry.payload.getList("replays"))
        {
            if (!replayType.isMap())
            {
                continue;
            }

            BaseType form = replayType.asMap().get("form");

            if (form != null && form.isMap())
            {
                count += replaceInNode(form, oldLink, newLink);
            }
        }

        return count;
    }

    private static int replaceInNode(BaseType node, String oldLink, String newLink)
    {
        int count = 0;

        if (node.isMap())
        {
            MapType map = node.asMap();

            for (String key : new ArrayList<>(map.keys()))
            {
                if (NON_LINK_KEYS.contains(key))
                {
                    continue;
                }

                BaseType value = map.get(key);

                if (value.isString())
                {
                    if (oldLink.equals(value.asString()))
                    {
                        map.putString(key, newLink);
                        count += 1;
                    }
                }
                else
                {
                    count += replaceInNode(value, oldLink, newLink);
                }
            }
        }
        else if (node.isList())
        {
            ListType list = node.asList();

            for (int i = 0; i < list.size(); i++)
            {
                BaseType value = list.get(i);

                if (value.isString())
                {
                    if (oldLink.equals(value.asString()))
                    {
                        list.remove(i);
                        list.add(i, new mchorse.bbs_mod.data.types.StringType(newLink));
                        count += 1;
                    }
                }
                else
                {
                    count += replaceInNode(value, oldLink, newLink);
                }
            }
        }

        return count;
    }

    /**
     * Repoints a broken character binding of a scene preset at another bundled slot.
     *
     * @param cameraIndex  index in {@code payload.cameras}
     * @param segmentIndex {@code -1} for the base binding ({@code bind}), otherwise the index in the
     *                     clip's {@code segments} list
     */
    public static boolean reassignBinding(PresetEntry entry, int cameraIndex, int segmentIndex, int newSlot)
    {
        if (entry == null || entry.kind != PresetKind.SCENE || entry.payload == null)
        {
            return false;
        }

        if (newSlot < 0 || segmentIndex < -1 || !entry.payload.has("replays", BaseType.TYPE_LIST))
        {
            return false;
        }

        ListType replays = entry.payload.getList("replays");

        if (newSlot >= replays.size())
        {
            return false;
        }

        if (!entry.payload.has("cameras", BaseType.TYPE_LIST))
        {
            return false;
        }

        ListType cameras = entry.payload.getList("cameras");

        if (cameraIndex < 0 || cameraIndex >= cameras.size() || !cameras.get(cameraIndex).isMap())
        {
            return false;
        }

        MapType cameraEntry = cameras.get(cameraIndex).asMap();
        MapType clip = cameraEntry.getMap("clip", null);

        if (clip == null)
        {
            return false;
        }

        if (segmentIndex < 0)
        {
            cameraEntry.putInt("bind", newSlot);
            clip.putInt("anchor_slot", newSlot);

            return true;
        }

        if (!clip.has("segments", BaseType.TYPE_LIST))
        {
            return false;
        }

        ListType segments = clip.getList("segments");

        if (segmentIndex >= segments.size() || !segments.get(segmentIndex).isMap())
        {
            return false;
        }

        MapType segment = segments.get(segmentIndex).asMap();

        segment.putInt("slot", newSlot);
        segment.putInt("mode", MovableCameraClipConst.ENTITY);

        return true;
    }

    /** All bundled character slots that can be offered for rebinding: {@code 0 .. characterCount-1}. */
    public static List<Integer> validSlots(PresetEntry entry)
    {
        List<Integer> slots = new ArrayList<>();

        if (entry == null || entry.kind != PresetKind.SCENE)
        {
            return slots;
        }

        for (int i = 0; i < entry.characterCount(); i++)
        {
            slots.add(i);
        }

        return slots;
    }

    /* ------------------------------------------------------------ BBS-backed defaults */

    private static boolean assetExists(Link link)
    {
        try
        {
            AssetProvider provider = BBSMod.getProvider();

            /* No provider (headless/test environment): do not report false positives. */
            return provider == null || provider.hasAsset(link);
        }
        catch (Throwable t)
        {
            return true;
        }
    }

    private static String readAssetText(Link link)
    {
        try
        {
            AssetProvider provider = BBSMod.getProvider();

            if (provider == null)
            {
                return null;
            }

            try (InputStream stream = provider.getAsset(link))
            {
                return mchorse.bbs_mod.utils.IOUtils.readText(stream);
            }
        }
        catch (Throwable t)
        {
            return null;
        }
    }

    private static boolean formTypeKnown(String type)
    {
        try
        {
            return BBSMod.getForms() == null || BBSMod.getForms().getTypeClass(Link.create(type)) != null;
        }
        catch (Throwable t)
        {
            return true;
        }
    }

    /** Mirrors {@code MovableCameraClip}'s anchor mode constants without dragging camera classes in. */
    private static final class MovableCameraClipConst
    {
        static final int WORLD = 0;
        static final int ENTITY = 1;
    }
}
