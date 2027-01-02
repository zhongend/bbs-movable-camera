package com.movablecamera.client.world;

import mchorse.bbs_mod.data.types.ListType;
import mchorse.bbs_mod.data.types.MapType;

import java.util.*;

/** Read-only projection of a saved film. Do not construct a second BBS editor,
 * run clip factories, or retain the potentially large replay payload. */
record FilmTimeline(int duration, List<Track> tracks, List<Marker> markers, NavigableSet<Integer> stops)
{
    record Block(int start, int end, String type, String title, boolean enabled) {}
    record Track(int layer, String actor, List<Block> blocks)
    {
        boolean camera() { return actor == null; }
    }
    record Marker(int tick, String title, int color) {}

    static FilmTimeline read(MapType data)
    {
        int duration = FilmCatalog.duration(data);
        List<Track> tracks = new ArrayList<>();
        List<Marker> markers = new ArrayList<>();
        TreeSet<Integer> stops = new TreeSet<>();
        for (var item : data.getList("markers"))
        {
            if (!item.isMap()) continue;
            MapType marker = item.asMap();
            int at = marker.getInt("tick");
            if (at < 0 || at >= duration) continue;
            markers.add(new Marker(at, marker.getString("title"), marker.getInt("color", 0xffcc44)));
            stops.add(at);
        }
        markers.sort(Comparator.comparingInt(Marker::tick));
        addTracks(tracks, data.getList("camera"), null, true, duration);
        for (Track track : tracks)
            for (Block block : track.blocks)
            {
                stops.add(block.start);
                if (block.end < duration) stops.add(block.end);
            }
        int index = 0;
        for (var item : data.getList("replays"))
        {
            if (!item.isMap()) continue;
            var replay = item.asMap();
            String name = replay.getString("label");
            if (name.isBlank()) name = replay.getString("name_tag");
            name = "#" + (++index) + (name.isBlank() ? "" : " " + name);
            boolean enabled = replay.getBool("enabled", true);
            int first = duration, last = -1;
            for (var channel : replay.getMap("keyframes"))
            {
                if (!channel.getValue().isMap()) continue;
                for (var key : channel.getValue().asMap().getList("keyframes"))
                {
                    if (!key.isMap()) continue;
                    int tick = key.asMap().getInt("tick");
                    first = Math.min(first, Math.max(0, tick));
                    last = Math.max(last, Math.min(duration - 1, tick));
                }
            }
            if (last >= first)
                tracks.add(new Track(-1, name, List.of(new Block(first, last + 1, "", name, enabled))));
            addTracks(tracks, replay.getList("actions"), name, enabled, duration);
        }
        return new FilmTimeline(duration, List.copyOf(tracks), List.copyOf(markers),
            Collections.unmodifiableNavigableSet(stops));
    }

    private static void addTracks(List<Track> result, ListType clips, String actor, boolean enabled, int duration)
    {
        // BBS draws layer zero at the bottom. Do not allocate empty rows for sparse layer IDs.
        Map<Integer, List<Block>> layers = new TreeMap<>(Comparator.reverseOrder());
        for (var item : clips)
        {
            if (!item.isMap()) continue;
            var clip = item.asMap();
            int start = clip.getInt("tick"), end = Math.min(duration, FilmCatalog.clipEnd(clip));
            if (start < 0 || end <= start) continue;
            var block = new Block(start, end, clip.getString("type"), clip.getString("title"),
                enabled && clip.getBool("enabled", true));
            layers.computeIfAbsent(Math.max(0, clip.getInt("layer")), k -> new ArrayList<>()).add(block);
        }
        layers.forEach((layer, blocks) ->
        {
            blocks.sort(Comparator.comparingInt(Block::start));
            result.add(new Track(layer, actor, List.copyOf(blocks)));
        });
    }
}
