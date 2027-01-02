package com.movablecamera.client.world;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import mchorse.bbs_mod.BBSSettings;
import mchorse.bbs_mod.audio.wav.WaveWriter;

/** Pure clock/readiness tests plus an off-screen FFmpeg encode and decode. No game, GPU or player saves. */
final class MovieExportTest
{
    private static int checks;
    private static void expect(boolean ok, String why)
    {
        if (!ok) throw new AssertionError(why);
        checks++;
    }

    private static void render(ExportFrames proof, Object world)
    {
        proof.begin(world, true);
        proof.film(world);
        proof.end(world);
        proof.blit();
    }

    static void run(Path temp) throws Exception
    {
        var proof = new ExportFrames(3, 0);
        var a = new Object();
        var b = new Object();
        proof.begin(a, true);
        proof.film(a);
        proof.end(a);
        expect(!proof.submit(a, 1, true, 10, 0), "no BBS texture");
        render(proof, a);
        expect(!proof.submit(b, 1, true, 10, 0), "wrong world");
        render(proof, b);
        expect(!proof.submit(b, 1, true, 10, 0), "incomplete streak");
        render(proof, b);
        expect(!proof.submit(b, 2, true, 10, 0), "camera moved while warming");
        render(proof, b);
        expect(!proof.submit(b, 2, false, 10, 0), "mesh upload pending");
        for (int i = 1; i <= 3; i++)
        {
            render(proof, b);
            expect(proof.submit(b, 2, true, 10, 0) == (i == 3), "need consecutive good frames");
        }
        render(proof, b);
        expect(proof.submit(b, 3, true, 10, 0), "normal camera movement");
        expect(!proof.submit(b, 3, true, 10, 0), "no stale blit");
        expect(ExportFrames.radius(8, 4) == 4 && ExportFrames.radius(0, 12) == 12, "wait through view edge");
        expect(ExportFrames.required(-3, 0, 3, false) && !ExportFrames.required(3, 3, 3, false), "circular custom radius");

        var gate = new ExportFrames(3, 750);
        render(gate, a);
        expect(!gate.prepared(a, false), "missing columns cannot start playback");
        render(gate, a);
        expect(gate.prepared(a, true), "start clock when columns arrived");
        expect(!gate.prepared(a, true), "preview cannot count twice");
        gate.reset();
        for (int i = 0; i < 100; i++)
        {
            render(gate, a);
            if (gate.submit(a, 1, true, 10, i)) throw new AssertionError("preview leaked into first recorded frame");
        }
        render(gate, a);
        expect(!gate.submit(a, 1, true, 11, 750), "late visibility update resets settling");
        gate.begin(a, false);
        gate.film(a);
        gate.end(a);
        gate.blit();
        expect(!gate.submit(a, 1, true, 11, 1600), "a queue draining mid-frame must wait for redraw");
        for (int i = 0; i < 3; i++)
        {
            render(gate, a);
            expect(!gate.submit(a, 1, true, 11, 1601 + i), "fresh time window after in-flight build");
        }
        render(gate, a);
        gate.reset();
        expect(!gate.submit(a, 1, true, 11, 2400), "chunk received after blit invalidates sampled image");
        for (int i = 0; i < 4; i++)
        {
            render(gate, a);
            expect(gate.submit(a, 1, true, 11, 2500 + i * 250) == (i == 3), "time and render count both required");
        }
        render(gate, a);
        expect(!gate.submit(a, 1, true, 12, 3300), "changed render list held even in the middle of a shot");
        render(gate, a);
        expect(gate.submit(a, 1, true, 12, 3301), "recheck a stationary render list");
        gate.begin(b, true);
        gate.film(a);
        gate.end(a);
        gate.blit();
        expect(!gate.submit(a, 1, true, 12, 3500), "world must match from START through blit");
        var toggles = new ArrayList<Boolean>();
        new MovieRendering().accept(id -> toggles::add);
        MovieRendering.enable();
        MovieRendering.release();
        expect(toggles.equals(List.of(true, false)), "renderer token acquired and released");

        for (int fps : new int[]{10, 20, 24, 25, 30, 59, 60, 120, 240})
        {
            var clock = new ExportClock(fps, 1, false, null);
            int ticks = 0;
            for (int i = 0; i < 1000; i++)
            {
                ticks += clock.advance(i);
                if (ticks != i * 20 / fps || clock.getCounter() != i ||
                    Math.abs(clock.fraction() - i * 20 % fps / (double) fps) > 0.000001)
                    throw new AssertionError("Bad tick at " + fps + " fps " + i);
                float fraction = clock.fraction();
                for (int n = 0; n < 10; n++)
                    if (clock.advance(30000 + i + n) != 0 || clock.fraction() != fraction
                        || clock.getCounter() != i) throw new AssertionError("wait advanced clock");
                clock.accepted();
            }
            expect(clock.getCounter() == 1000, "1000 samples with loading holds at " + fps);
        }
        var sync = new ExportClock(20, 1, false, null);
        expect(sync.advance(0) == 0 && sync.serverReady(), "initial paused action state");
        sync.accepted();
        expect(sync.advance(50) == 1 && !sync.serverReady(), "wait for the server tick");
        sync.lastServerTicks = 1;
        expect(sync.advance(55) == 0 && !sync.serverReady(), "wait for the end of the integrated-server tick");
        sync.serverTickEnded();
        expect(!sync.serverReady(), "late server completion cannot validate a stale render");
        expect(sync.advance(60) == 0 && sync.serverReady() && sync.getCounter() == 1, "redraw the same tick");
        var clock = new ExportClock(60, 2, true, null);
        clock.advance(0);
        clock.accepted();
        clock.advance(1);
        expect(!clock.pending(), "held frames");
        clock.advance(2);
        expect(!clock.pending(), "fps limit");
        clock.advance(40);
        expect(clock.pending() && clock.getCounter() == 1, "resume held frame");
        expect(ExportShot.count(1, 24) == 2 && ExportShot.count(20, 24) == 24, "half-open cut");
        var black = new TransitionPlan("B", "b", 51, false, 0, 200, 100, 200, false);
        var freeze = new TransitionPlan("C", "c", 13, true, 2, 0, 100, 200, true);
        var instant = new TransitionPlan("B", "b", 0, false, 2, 0, 0, 200, false);
        var initial = ExportShot.of(0, 60, 60, 0, null, instant);
        expect(initial.frames() == 1 && initial.total() == 0, "no phantom frames on a leading freeze at 60 fps");
        var first = ExportShot.of(0, 6, 20, 4, null, black);
        expect(first.reveal() == 0, "first shot has no reveal");
        var second = ExportShot.of(51, 100, 20, 59, black, freeze);
        var third = ExportShot.of(13, 21, 20, 21, freeze, null);
        expect(first.frames() == 6 && first.total() == 10 && first.cut() == 8, "pad a short fade tail");
        expect(second.tick(2, 20) == 53 && second.total() == 10, "nonzero destination");
        expect(third.total() == 8, "final shot length");
        var overlap = ExportShot.of(0, 2, 24, 1, black, black);
        expect(overlap.fadeAt() == 2 && overlap.cut() == 6 && overlap.reveal() == 2 && overlap.total() == 9,
            "incoming image reaches full frame before outgoing fade");
        var timeline = new ExportShot.Timeline(0);
        int aggregate = 0;
        for (int i = 0; i < 180; i++) aggregate += timeline.plan(0, 1, 24, 1, null, null).total();
        expect(aggregate == 216, "fractional frame remainder accumulates across repeated cuts");
        var supersampled = new ExportShot.Timeline(2);
        int blurTotal = 0;
        for (int i = 0; i < 180; i++) blurTotal += supersampled.plan(0, 1, 96, 1, null, null).total();
        expect(blurTotal == 864 && blurTotal % 4 == 0, "motion-blur samples stay grouped at final frame rate");
        var white = new TransitionPlan("B", "b", 1, true, 1, 100, 0, 100, true);
        var pixels = new byte[]{5, 7, 9};
        ExportShot.of(0, 5, 20, 1, null, white).compose(pixels, null, 2);
        expect((pixels[0] & 255) == 255 && (pixels[2] & 255) == 255, "white flash");
        expect(MovieAudio.samples(24, 24) == 48000 && MovieAudio.samples(10, 20) == 24000, "sample clock");
        System.out.println("Movie scheduling and terrain checks passed: " + checks);
        if (!available("ffmpeg") || !available("ffprobe"))
        {
            System.out.println("Optional movie encode test skipped (ffmpeg/ffprobe unavailable)");
            return;
        }
        Path folder = Files.createDirectory(temp.resolve("视频 导出"));
        var format = new MovieWriter.Format("ffmpeg", BBSSettings.DEFAULT_FFMPEG_ARGUMENTS,
            BBSSettings.DEFAULT_MUX_FFMPEG_ARGUMENTS, 24, 16, 20, 0);
        Path existing = Files.writeString(folder.resolve("镜头 A.mp4"), "untouched");
        MovieWriter writer = new MovieWriter(folder, "镜头 A", format);
        try
        {
            Path pcm = writer.staging.resolve("tone.wav");
            try (var out = new BufferedOutputStream(Files.newOutputStream(pcm)))
            {
                WaveWriter.writeHeader(out, 2, 48000, 16, 48000 * 4);
                for (int i = 0; i < 48000; i++)
                {
                    int value = (int) (8000 * Math.sin(2 * Math.PI * 440 * i / 48000));
                    for (int c = 0; c < 2; c++) { out.write(value); out.write(value >>> 8); }
                }
            }
            send(writer, first, 2);
            writer.audio.append(pcm, first);
            Thread.sleep(150);
            send(writer, second, 0);
            writer.audio.append(null, second);
            Thread.sleep(300);
            send(writer, third, 1);
            writer.audio.append(pcm, third);
            writer.finish();
            Path path = writer.result.get(30, TimeUnit.SECONDS);
            expect(Files.readString(existing).equals("untouched") && !existing.equals(path), "unique output");
            byte[] rgb = decode("ffmpeg", "-v", "error", "-i", path.toString(), "-an",
                "-f", "rawvideo", "-pix_fmt", "rgb24", "-");
            int stride = 24 * 16 * 3;
            expect(rgb.length == stride * 28, "expected 28 frames, got " + rgb.length / stride);
            expect((rgb[0] & 255) > 220, "red source");
            for (int i = 7; i <= 10; i++)
                expect((rgb[stride * i] & 255) < 15 && (rgb[stride * i + 2] & 255) < 15, "black hold");
            for (int i = 14; i <= 20; i++) expect((rgb[stride * i + 2] & 255) > 220, "blue freeze");
            expect((rgb[stride * 27 + 1] & 255) > 220, "last green frame retained");
            String duration = new String(decode("ffprobe", "-v", "error", "-select_streams", "v:0",
                "-show_entries", "stream=duration", "-of", "csv=p=0", path.toString())).trim();
            expect(Math.abs(Double.parseDouble(duration) - 1.4) < .002, "no wait time in movie");
            byte[] sound = decode("ffmpeg", "-v", "error", "-i", path.toString(), "-vn",
                "-f", "s16le", "-ac", "1", "-ar", "48000", "-");
            expect(sound.length >= 130000 && energy(sound, 0.1) > 500 && energy(sound, 0.7) < 100
                && energy(sound, 1.2) > 500, "audio, silence and resumed audio");
            expect(!Files.exists(writer.staging), "temporary files removed");
            System.out.println("FFmpeg decoded 28 frames, 1.4 s, A / black / B / freeze / C, aligned stereo audio");
        }
        finally { writer.cancel(); }
        var bad = new MovieWriter(folder, "BadEncoder", new MovieWriter.Format(
            folder.resolve("missing-encoder").toString(), format.arguments(), format.mux(), 24, 16, 20, 0));
        try { bad.result.get(10, TimeUnit.SECONDS); throw new AssertionError("missing encoder succeeded"); }
        catch (ExecutionException error) { expect(error.getCause() instanceof IOException, "missing encoder reported"); }
        expect(!Files.exists(folder.resolve("BadEncoder.mp4")), "no output from a failed encoder");

        String blurArgs = "-f rawvideo -pix_fmt bgr24 -s %WIDTH%x%HEIGHT% -r %FPS% -i - -vf %FILTERS% -c:v libx264 -preset ultrafast -pix_fmt yuv420p %NAME%.mp4";
        var fast = new MovieWriter(folder, "Short", new MovieWriter.Format(
            format.encoder(), blurArgs, format.mux(), 24, 16, 60, 2));
        try
        {
            send(fast, initial, 2);
            var shortShot = new ExportShot.Timeline(2).plan(0, 1, 240, 1, instant, null);
            send(fast, shortShot, 1);
            fast.finish();
            Path path = fast.result.get(30, TimeUnit.SECONDS);
            byte[] data = decode("ffmpeg", "-v", "error", "-i", path.toString(), "-an",
                "-f", "rawvideo", "-pix_fmt", "rgb24", "-");
            expect(data.length == 24 * 16 * 3 * 3 && (data[0] & 255) > 200,
                "motion-blur export preserves three output frames and freezes the previous red shot");
        }
        finally { fast.cancel(); }
        for (int retry = 0; retry < 8; retry++)
        {
            var cancelled = new MovieWriter(folder, "Cancelled", format);
            if (retry % 2 == 0) send(cancelled, first, 2);
            cancelled.cancel();
            cancelled.cancel();
            try { cancelled.result.get(10, TimeUnit.SECONDS); throw new AssertionError("published cancelled export"); }
            catch (ExecutionException | CancellationException expected) {}
            expect(!Files.exists(folder.resolve("Cancelled.mp4")), "Esc leaves no final file");
            expect(!Files.exists(cancelled.staging), "cancelled worker released file handles");
        }
        System.out.println("Movie export checks passed: " + checks);
    }

    /** The UI test supplies shots from actual BBS films, including a reloaded
     * copy of A. Feed deliberately green loading frames through the same gate
     * as red/blue film frames, and inspect every decoded frame of the result. */
    static void encodeRoundTrip(ExportShot... shots) throws Exception
    {
        if (!available("ffmpeg") || !available("ffprobe")) return;
        Path folder = Files.createTempDirectory("bbs-round-trip-").toRealPath();
        var format = new MovieWriter.Format("ffmpeg", BBSSettings.DEFAULT_FFMPEG_ARGUMENTS,
            BBSSettings.DEFAULT_MUX_FFMPEG_ARGUMENTS, 24, 16, 20, 0);
        var writer = new MovieWriter(folder, "roundtrip", format);
        var proof = new ExportFrames(8, 750);
        int skipped = 0;
        try
        {
            for (int i = 0; i < shots.length; i++)
            {
                var world = new Object();
                var shot = shots[i];
                var clock = new ExportClock(20, 1, false, writer);
                proof.reset();
                long wall = 0;
                long limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
                while (clock.getCounter() < shot.frames())
                {
                    if (System.nanoTime() > limit) throw new AssertionError("stuck round trip");
                    if (writer.result.isDone()) writer.result.join();
                    clock.advance(wall + 50);
                    // The synthetic chunk events belong to scheduled renders,
                    // independent of how fast the real encoder consumes its queue.
                    if (!clock.pending()) { Thread.sleep(2); continue; }
                    wall += 50;
                    if (!clock.serverReady())
                    {
                        clock.lastServerTicks = clock.serverTicks;
                        clock.serverTickEnded();
                        continue;
                    }
                    // Late chunk after 600 ms, then a rebuild and one more late
                    // visibility change. Earliest safe frame is 900 + 750 ms.
                    if (wall == 600) proof.reset();
                    proof.begin(world, wall != 800);
                    proof.film(world);
                    proof.end(world);
                    proof.blit();
                    boolean loading = wall < 1650;
                    if (!proof.submit(world, 0, wall >= 100 && wall != 650, wall < 900 ? 15 : 16, wall))
                    {
                        skipped++;
                        continue;
                    }
                    var pixels = writer.acquire();
                    Arrays.fill(pixels, (byte) 0);
                    int channel = loading ? 1 : i == 1 ? 0 : 2;
                    for (int j = channel; j < pixels.length; j += 3) pixels[j] = (byte) 255;
                    writer.submit(shot, clock.getCounter(), pixels);
                    clock.accepted();
                }
            }
            writer.finish();
            var output = writer.result.get(30, TimeUnit.SECONDS);
            byte[] rgb = decode("ffmpeg", "-v", "error", "-i", output.toString(), "-an",
                "-f", "rawvideo", "-pix_fmt", "rgb24", "-");
            int stride = 24 * 16 * 3;
            expect(rgb.length == 30 * stride, "round trip has " + rgb.length / stride + " frames instead of 30");
            expect(skipped == 96, "expected 96 loading draws, rejected " + skipped);
            for (int i = 0; i < 30; i++)
            {
                int base = i * stride;
                int channel = i >= 5 && i < 10 ? 2 : 0;
                for (int j = base; j < base + stride; j += 3)
                    if ((rgb[j + channel] & 255) < 210 || (rgb[j + 1] & 255) > 20)
                        throw new AssertionError("wrong shot or loading frame exported at " + i);
            }
            System.out.println("FFmpeg round trip: 30 frames (5 A, 5 B, 20 A), " + skipped
                + " rejected draws, no green loading frames.");
            Files.deleteIfExists(output);
            Files.deleteIfExists(folder);
        }
        finally { writer.cancel(); }
    }

    private static double energy(byte[] sound, double time)
    {
        int offset = (int) (time * 48000) * 2;
        double total = 0;
        for (int i = offset; i < offset + 2400; i += 2)
            total += Math.abs((short) ((sound[i] & 255) | sound[i + 1] << 8));
        return total / 1200;
    }

    private static void send(MovieWriter writer, ExportShot shot, int channel) throws Exception
    {
        long before = System.nanoTime();
        for (int n = 0; n < shot.frames(); n++)
        {
            while (!writer.available())
            {
                if (writer.result.isDone()) writer.result.join();
                if (System.nanoTime() - before > 10_000_000_000L) throw new AssertionError("encoder stalled");
                Thread.sleep(5);
            }
            var pixels = writer.acquire();
            Arrays.fill(pixels, (byte) 0);
            for (int i = channel; i < pixels.length; i += 3) pixels[i] = (byte) 255;
            writer.submit(shot, n, pixels);
        }
    }

    private static boolean available(String name)
    {
        try { return decode(name, "-version").length > 0; }
        catch (Exception absent) { return false; }
    }

    private static byte[] decode(String... args) throws Exception
    {
        var process = new ProcessBuilder(args).redirectError(ProcessBuilder.Redirect.INHERIT).start();
        try (var in = process.getInputStream())
        {
            var data = in.readAllBytes();
            if (!process.waitFor(10, TimeUnit.SECONDS) || process.exitValue() != 0) throw new IOException("Decoder failed");
            return data;
        }
        finally { if (process.isAlive()) process.destroyForcibly(); }
    }
}
