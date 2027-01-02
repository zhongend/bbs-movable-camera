package com.movablecamera.client.world;

import com.movablecamera.clip.WorldSwitchClip;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** Exactly one video encoder for the entire chain. The render thread never waits on its pipe. */
final class MovieWriter
{
    record Format(String encoder, String arguments, String mux, int width, int height, int fps, int blur) {}
    private record Sample(ExportShot shot, int index, byte[] pixels) {}
    private static final Sample END = new Sample(null, 0, null);
    private final BlockingQueue<Sample> queue = new ArrayBlockingQueue<>(4);
    private final BlockingQueue<byte[]> pool = new ArrayBlockingQueue<>(3);
    private final Format format;
    private final Path folder;
    private final String name;
    final Path staging;
    final MovieAudio audio;
    final CompletableFuture<Path> result = new CompletableFuture<>();
    private volatile Process process;
    private volatile boolean cancelled;
    private boolean published;
    private final Thread worker;
    private byte[] frozen;
    private long written;
    private volatile long progress;

    MovieWriter(Path folder, String name, Format format) throws IOException
    {
        if (name.isBlank() || name.equals(".") || name.equals("..") || name.contains("/") || name.contains("\\"))
            throw new IOException("Invalid movie name");
        this.name = name;
        this.format = format;
        this.folder = folder.toRealPath();
        int bytes = Math.multiplyExact(3, Math.multiplyExact(format.width, format.height));
        for (int i = 0; i < 3; i++) pool.add(new byte[bytes]);
        staging = Files.createTempDirectory(this.folder, ".bbs-cross-");
        audio = new MovieAudio(staging.resolve("track.wav"), format.fps);
        worker = new Thread(this::encode, "Movable Camera film encoder");
        worker.setDaemon(true);
        worker.start();
    }

    boolean available() { return !pool.isEmpty(); }
    byte[] acquire() { return pool.remove(); }
    long progress() { return progress; }
    void submit(ExportShot shot, int index, byte[] pixels) { queue.add(new Sample(shot, index, pixels)); }
    void finish() { queue.add(END); }

    synchronized void cancel()
    {
        if (published || cancelled) return;
        cancelled = true;
        Process running = process;
        if (running != null) running.destroyForcibly();
        // Wake a waiting encoder without interrupting its process.waitFor or
        // file cleanup. The extra queue slot is reserved for this sentinel.
        queue.offer(END);
    }

    private void check() throws IOException
    {
        if (cancelled) throw new InterruptedIOException("Cancelled");
    }

    private Path launch(boolean merge, Path video) throws IOException
    {
        check();
        String[] tokens = (merge ? format.mux : format.arguments).trim().split(" +");
        String output = tokens[tokens.length - 1];
        if (!output.matches("%NAME%[.][a-zA-Z0-9]{1,12}"))
            throw new IOException("BBS encoder must produce a single %NAME%.extension file");
        String stem = merge ? "mix" : "video";
        Path path = staging.resolve(output.replace("%NAME%", stem));
        var args = new ArrayList<String>();
        args.add(format.encoder);
        args.add("-nostdin");
        String filters = "vflip" + ",tblend=all_mode=average,framestep=2".repeat(format.blur);
        // tblend timestamps each group at its last sample. Rebase before CFR
        // encoding or FFmpeg may duplicate the first group and shift the audio.
        if (format.blur > 0) filters += ",setpts=PTS-STARTPTS";
        for (var token : tokens)
        {
            args.add(token.replace("%WIDTH%", "" + format.width).replace("%HEIGHT%", "" + format.height)
                .replace("%FPS%", "" + format.fps).replace("%FILTERS%", filters)
                .replace("%NAME%", stem).replace("%AUDIO_TRACK%", "track.wav")
                .replace("%VIDEO%", video == null ? "" : video.getFileName().toString()));
        }
        process = new ProcessBuilder(args).directory(staging.toFile()).redirectErrorStream(true)
            .redirectOutput(staging.resolve(stem + ".log").toFile()).start();
        check();
        return path;
    }

    private void verify(Path path) throws Exception
    {
        if (!process.waitFor(120, TimeUnit.SECONDS) || process.exitValue() != 0 ||
            !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || Files.size(path) == 0)
            throw new IOException("Encoder failed, see " + staging);
    }

    private void writeSample(OutputStream pipe, Sample sample) throws IOException
    {
        var shot = sample.shot;
        var pixels = sample.pixels;
        boolean last = sample.index + 1 == shot.frames();
        int end = last ? shot.total() : sample.index + 1;
        if (last && shot.outgoing() != null && shot.outgoing().effect() == WorldSwitchClip.FREEZE)
        {
            // Freeze the last clean image, including at a zero-length leading cut.
            shot.compose(pixels, frozen, sample.index);
            frozen = pixels.clone();
            for (int i = sample.index; i < end; i++) { check(); pipe.write(frozen); written++; progress++; }
            return;
        }
        // A long solid hold can reuse the composed frame directly. Re-blend
        // only the tail of a fade that extends past the source footage.
        int changingUntil = Math.min(shot.cut(), end);
        byte[] base = changingUntil > sample.index + 1 ? pixels.clone() : null;
        for (int i = sample.index; i < end; i++)
        {
            check();
            if (i < changingUntil)
            {
                if (i > sample.index) System.arraycopy(base, 0, pixels, 0, pixels.length);
                shot.compose(pixels, frozen, i);
            }
            else if (i == shot.cut() && shot.fadeAt() == shot.cut())
                shot.compose(pixels, frozen, i); // direct cut to a solid hold
            pipe.write(pixels);
            written++;
            progress++;
        }
        if (last) frozen = null;
    }

    private synchronized Path publish(Path input) throws IOException
    {
        check();
        String ext = input.getFileName().toString();
        ext = ext.substring(ext.lastIndexOf('.'));
        for (int n = 0; ; n++)
        {
            Path output = folder.resolve(name + (n == 0 ? "" : " (" + n + ")") + ext);
            try
            {
                Files.move(input, output);
                published = true;
                return output;
            }
            catch (FileAlreadyExistsException taken) { /* never overwrite another export */ }
        }
    }

    private void encode()
    {
        Path output = null;
        Throwable failure = null;
        try
        {
            Path video = launch(false, null);
            try (var pipe = process.getOutputStream())
            {
                while (true)
                {
                    check();
                    Sample sample = queue.poll(250, TimeUnit.MILLISECONDS);
                    check();
                    if (sample == null)
                    {
                        if (!process.isAlive()) throw new IOException("Encoder exited early, see " + staging);
                        continue;
                    }
                    if (sample == END) break;
                    writeSample(pipe, sample);
                    pool.add(sample.pixels);
                }
            }
            verify(video);
            if (written == 0) throw new IOException("Empty export");
            if (audio.finish(written))
            {
                video = launch(true, video);
                verify(video);
            }
            output = publish(video);
        }
        catch (Throwable error) { failure = error; }
        finally
        {
            if (process != null && process.isAlive())
            {
                process.destroyForcibly();
                // Windows keeps the log and movie handles until the child exits.
                // This is the encoder worker, never the client/render thread.
                try { process.waitFor(5, TimeUnit.SECONDS); }
                catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
            }
            // Preserve logs and intermediate streams after an encoder error for recovery.
            if (cancelled || published) cleanup();
            if (failure != null) result.completeExceptionally(failure);
            else result.complete(output);
        }
    }

    private void cleanup()
    {
        // A just-closed file can still have a transient sharing violation on
        // Windows. Only retry this job's private directory, on the encoder thread.
        for (int attempt = 0; attempt < 7; attempt++)
        {
            try
            {
                if (Files.notExists(staging, LinkOption.NOFOLLOW_LINKS)) return;
                if (!Files.isDirectory(staging, LinkOption.NOFOLLOW_LINKS)) return;
                try (var files = Files.newDirectoryStream(staging))
                {
                    for (Path file : files)
                        if (Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) Files.deleteIfExists(file);
                }
                Files.deleteIfExists(staging);
                return;
            }
            catch (IOException busy)
            {
                if (attempt == 6)
                {
                    WorldSwitcher.LOG.warn("Could not remove temporary movie files at {}", staging, busy);
                    return;
                }
                try { Thread.sleep(10L << attempt); }
                catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); return; }
            }
        }
    }
}
