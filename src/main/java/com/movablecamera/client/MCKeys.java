package com.movablecamera.client;

import mchorse.bbs_mod.l10n.L10n;
import mchorse.bbs_mod.l10n.keys.IKey;

/** Every label this addon shows. Texts live in assets/movablecamera/assets/lang/{en_us,zh_cn}.json. */
public final class MCKeys
{
    private static IKey k(String path)
    {
        return L10n.lang("movablecamera." + path);
    }

    private MCKeys()
    {}

    /* Clip panel */
    public static final IKey SECTION_ANCHOR = k("clip.section.anchor");
    public static final IKey MODE_WORLD = k("clip.mode.world");
    public static final IKey MODE_ENTITY = k("clip.mode.entity");
    public static final IKey ANCHOR_POS = k("clip.anchor_pos");
    public static final IKey ANCHOR_POS_X = k("clip.anchor_pos.x");
    public static final IKey ANCHOR_POS_Y = k("clip.anchor_pos.y");
    public static final IKey ANCHOR_POS_Z = k("clip.anchor_pos.z");
    public static final IKey ANCHOR_ROT = k("clip.anchor_rot");
    public static final IKey ANCHOR_YAW = k("clip.anchor_rot.yaw");
    public static final IKey ANCHOR_PITCH = k("clip.anchor_rot.pitch");
    public static final IKey ANCHOR_ROLL = k("clip.anchor_rot.roll");
    public static final IKey ENTITY_NONE = k("clip.entity.none");
    public static final IKey ENTITY_SELECT = k("clip.entity.select");
    public static final IKey ENTITY_SELECT_TOOLTIP = k("clip.entity.select.tooltip");
    public static final IKey FOLLOW_PITCH = k("clip.follow_pitch");
    public static final IKey FOLLOW_PITCH_TOOLTIP = k("clip.follow_pitch.tooltip");
    public static final IKey BTN_REBASE = k("clip.button.rebase");
    public static final IKey BTN_REBASE_TOOLTIP = k("clip.button.rebase.tooltip");
    public static final IKey BTN_RESET = k("clip.button.reset");
    public static final IKey BTN_RESET_TOOLTIP = k("clip.button.reset.tooltip");
    public static final IKey PICK_REPLAY_TITLE = k("clip.pick_replay.title");
    public static final IKey MSG_NO_FILM = k("clip.msg.no_film");
    public static final IKey MSG_ENTITY_MISSING = k("clip.msg.entity_missing");
    public static final IKey MSG_REBASED = k("clip.msg.rebased");
    public static final IKey MSG_RESET = k("clip.msg.reset");

    /* Film editor tool + browser overlay */
    public static final IKey TOOL_BUTTON = k("tool.button");
    public static final IKey TOOL_BUTTON_TOOLTIP = k("tool.button.tooltip");
    public static final IKey BROWSE_TITLE = k("browse.title");
    public static final IKey BROWSE_SEARCH = k("browse.search");
    public static final IKey BROWSE_EMPTY = k("browse.empty");
    public static final IKey BROWSE_PLACEMENT = k("browse.placement");
    public static final IKey BROWSE_PLACE_X = k("browse.place.x");
    public static final IKey BROWSE_PLACE_Y = k("browse.place.y");
    public static final IKey BROWSE_PLACE_Z = k("browse.place.z");
    public static final IKey BROWSE_PLACE_ZERO = k("browse.place.zero");
    public static final IKey BROWSE_PLACE_PLAYER = k("browse.place.player");
    public static final IKey BROWSE_PLACE_CAMERA = k("browse.place.camera");
    public static final IKey BROWSE_TARGET_ENTITY = k("browse.target_entity");
    public static final IKey BROWSE_BIND_BUTTON = k("browse.bind");
    public static final IKey BROWSE_BIND_TOOLTIP = k("browse.bind.tooltip");
    public static final IKey BROWSE_APPLY = k("browse.apply");
    public static final IKey BROWSE_APPLY_TOOLTIP = k("browse.apply.tooltip");
    public static final IKey BROWSE_NO_ENTITY = k("browse.no_entity");
    public static final IKey BROWSE_ENTITY_NEEDED = k("browse.entity_needed");
    public static final IKey BROWSE_NO_FILM = k("browse.no_film");
    public static final IKey BROWSE_DETAILS = k("browse.details");
    public static final IKey BROWSE_CAPTURE_TITLE = k("browse.capture.title");
    public static final IKey BROWSE_CAPTURE_CAMERA = k("browse.capture.camera");
    public static final IKey BROWSE_CAPTURE_CAMERA_TOOLTIP = k("browse.capture.camera.tooltip");
    public static final IKey BROWSE_CAPTURE_SCENE = k("browse.capture.scene");
    public static final IKey BROWSE_CAPTURE_SCENE_TOOLTIP = k("browse.capture.scene.tooltip");
    public static final IKey BROWSE_CAPTURE_NEED_CLIP = k("browse.capture.need_clip");
    public static final IKey BROWSE_CAPTURE_SCENE_TITLE = k("browse.capture.scene.title");
    public static final IKey BROWSE_CAPTURE_SCENE_HINT = k("browse.capture.scene.hint");
    public static final IKey BROWSE_CAPTURE_CAM_NEEDED = k("browse.capture.cam_needed");
    public static final IKey BROWSE_CAPTURE_NO_REPLAYS = k("browse.capture.no_replays");
    public static final IKey BROWSE_CAPTURE_CHARS_TITLE = k("browse.capture.chars.title");
    public static final IKey BROWSE_CAPTURE_CHARS_HINT = k("browse.capture.chars.hint");
    public static final IKey BROWSE_APPLIED = k("browse.applied");
    public static final IKey BROWSE_APPLY_FAILED = k("browse.apply_failed");
    public static final IKey BROWSE_CAPTURED = k("browse.captured");
    public static final IKey BROWSE_CAPTURED_BUNDLED = k("browse.captured_bundled");
    public static final IKey META_CHARACTERS = k("meta.characters");
    public static final IKey META_BOUND_CHARACTER = k("meta.bound_character");
    public static final IKey META_ROOT_WORLD = k("meta.root_world");
    public static final IKey MSG_BUNDLE_CHARACTER_MISSING = k("msg.bundle_character_missing");
    public static final IKey MSG_PICK_CHARACTER = k("msg.pick_character");
    public static final IKey NEW_SCENE_DEFAULT_NAME = k("preset.default_scene_name");
    public static final IKey NEW_CHARS_DEFAULT_NAME = k("preset.default_chars_name");

    /* Preset manager panel + shared form labels */
    public static final IKey MANAGER_TITLE = k("manager.title");
    public static final IKey KIND_CAMERA = k("kind.camera");
    public static final IKey KIND_SCENE = k("kind.scene");
    public static final IKey KIND_CHARACTER = k("kind.character");
    public static final IKey FILTER_ALL = k("filter.all");
    public static final IKey FILTER_CAMERA = k("filter.camera");
    public static final IKey FILTER_SCENE = k("filter.scene");
    public static final IKey FILTER_CHARACTER = k("filter.character");
    public static final IKey FILTER_FAVORITES = k("filter.favorites");
    public static final IKey FILTER_ALL_CATEGORIES = k("filter.all_categories");
    public static final IKey SEARCH = k("common.search");
    public static final IKey EMPTY_LIBRARY = k("manager.empty");
    public static final IKey EMPTY_SELECTION = k("manager.no_selection");
    public static final IKey META_NAME = k("meta.name");
    public static final IKey META_DESCRIPTION = k("meta.description");
    public static final IKey META_CATEGORY = k("meta.category");
    public static final IKey META_TAGS = k("meta.tags");
    public static final IKey META_KIND = k("meta.kind");
    public static final IKey META_CREATED = k("meta.created");
    public static final IKey META_UPDATED = k("meta.updated");
    public static final IKey META_USAGE = k("meta.usage");
    public static final IKey META_KEYS = k("meta.keys");
    public static final IKey META_DURATION = k("meta.duration");
    public static final IKey META_REPLAYS = k("meta.replays");
    public static final IKey META_CAMERAS = k("meta.cameras");
    public static final IKey META_ID = k("meta.id");
    public static final IKey META_SOURCE = k("meta.source");
    public static final IKey META_NEEDS_ENTITY = k("meta.needs_entity");
    public static final IKey META_ENTITY_ROOTED = k("meta.entity_rooted");
    public static final IKey META_HISTORY = k("meta.history");
    public static final IKey META_FAVORITE = k("meta.favorite");
    public static final IKey BTN_SAVE = k("button.save");
    public static final IKey BTN_DUPLICATE = k("button.duplicate");
    public static final IKey BTN_DELETE = k("button.delete");
    public static final IKey BTN_EXPORT = k("button.export");
    public static final IKey BTN_EXPORT_BBS = k("button.export_bbs");
    public static final IKey BTN_EXPORT_BBS_TOOLTIP = k("button.export_bbs.tooltip");
    public static final IKey BTN_IMPORT = k("button.import");
    public static final IKey BTN_OPEN_FOLDER = k("button.open_folder");
    public static final IKey BTN_REFRESH = k("button.refresh");
    public static final IKey BTN_IMPORT_TOOLTIP = k("button.import.tooltip");
    public static final IKey BTN_EXPORT_TOOLTIP = k("button.export.tooltip");
    public static final IKey BTN_CREATE_PRESET = k("button.create");
    public static final IKey CONFIRM_DELETE_TITLE = k("confirm.delete.title");
    public static final IKey CONFIRM_DELETE_TEXT = k("confirm.delete.text");
    public static final IKey MSG_SAVED = k("msg.saved");
    public static final IKey MSG_NAME_EMPTY = k("msg.name_empty");
    public static final IKey MSG_DELETED = k("msg.deleted");
    public static final IKey MSG_EXPORTED = k("msg.exported");
    public static final IKey MSG_EXPORT_FAILED = k("msg.export_failed");
    public static final IKey MSG_IMPORT_NONE = k("msg.import_none");
    public static final IKey MSG_IMPORTED = k("msg.imported");
    public static final IKey MSG_STORE_ERROR = k("msg.store_error");
    public static final IKey NEW_PRESET_DEFAULT_NAME = k("preset.default_name");
    public static final IKey ENTITY_BOUND_TOOLTIP = k("browse.entity_bound");

    /* v1.3: binding schedule */
    public static final IKey SECTION_SWITCHES = k("clip.section.switches");
    public static final IKey SHOW_PATH = k("clip.show_path");
    public static final IKey SHOW_PATH_TOOLTIP = k("clip.show_path.tooltip");
    public static final IKey SHOW_GIZMO = k("clip.show_gizmo");
    public static final IKey SHOW_GIZMO_TOOLTIP = k("clip.show_gizmo.tooltip");
    public static final IKey BTN_ADD_SWITCH = k("clip.switch.add");
    public static final IKey BTN_ADD_SWITCH_TOOLTIP = k("clip.switch.add.tooltip");
    public static final IKey BTN_CLEAR_SWITCHES = k("clip.switch.clear");
    public static final IKey BTN_CLEAR_SWITCHES_TOOLTIP = k("clip.switch.clear.tooltip");
    public static final IKey SWITCH_ENTITY = k("clip.switch.entity");
    public static final IKey SWITCH_WORLD = k("clip.switch.world");
    public static final IKey SWITCH_WORLD_HINT = k("clip.switch.world.hint");
    public static final IKey PICK_SWITCH_TITLE = k("clip.switch.pick_title");
    public static final IKey MSG_SWITCH_ADDED = k("clip.switch.msg.added");
    public static final IKey MSG_SWITCH_WORLD_ADDED = k("clip.switch.msg.added_world");
    public static final IKey MSG_SWITCH_CLEARED = k("clip.switch.msg.cleared");
    public static final IKey SEG_EDIT_TITLE = k("segment.edit.title");
    public static final IKey SEG_START = k("segment.start");
    public static final IKey SEG_BINDING = k("segment.binding");
    public static final IKey BIND_CHARACTER = k("segment.binding.character");
    public static final IKey SEG_OFFSET_POS = k("segment.offset.pos");
    public static final IKey SEG_OFFSET_ROT = k("segment.offset.rot");
    public static final IKey SEG_REMOVE = k("segment.remove");

    /* v1.3: dependency check */
    public static final IKey BTN_CHECK_DEPS = k("deps.check");
    public static final IKey BTN_CHECK_DEPS_TOOLTIP = k("deps.check.tooltip");
    public static final IKey DEP_TITLE = k("deps.title");
    public static final IKey DEP_OK = k("deps.ok");
    public static final IKey DEP_SUMMARY = k("deps.summary");
    public static final IKey DEP_KIND_MODEL = k("deps.kind.model");
    public static final IKey DEP_KIND_TEXTURE = k("deps.kind.texture");
    public static final IKey DEP_KIND_RESOURCE = k("deps.kind.resource");
    public static final IKey DEP_KIND_FORM = k("deps.kind.form");
    public static final IKey DEP_KIND_BINDING = k("deps.kind.binding");
    public static final IKey DEP_KIND_DATA = k("deps.kind.data");
    public static final IKey DEP_FROM_MODEL = k("deps.from_model");
    public static final IKey DEP_REPLACE = k("deps.replace");
    public static final IKey DEP_REPLACE_MODEL = k("deps.replace_model");
    public static final IKey DEP_BIND_SLOT = k("deps.bind_slot");
    public static final IKey DEP_PROCEED = k("deps.proceed");
    public static final IKey DEP_REBIND_TITLE = k("deps.rebind.title");
    public static final IKey DEP_REBIND_MESSAGE = k("deps.rebind.message");
    public static final IKey DEP_REBIND_MESSAGE_MODEL = k("deps.rebind.message_model");
    public static final IKey DEP_REBOUND = k("deps.rebound");
    public static final IKey DEP_REBIND_INVALID = k("deps.rebind.invalid");
    public static final IKey MSG_DEPS_OK = k("deps.msg.ok");
    public static final IKey MSG_IMPORT_DEPS = k("deps.msg.import_issues");
}
