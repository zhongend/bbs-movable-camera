package com.movablecamera.client.world;

import mchorse.bbs_mod.audio.wav.WaveWriter;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;

/** Concatenate BBS stereo PCM mixes on the video sample clock. Unrecorded waits contribute no samples. */
final class MovieAudio
{
    private final Path file;
    private final int fps;
    private long frames;
    private boolean audible;

    MovieAudio(Path file, int fps) { this.file = file; this.fps = fps; }

    static long samples(long frames, int fps) { return Math.round(frames * 48000D / fps); }

    void append(Path mix, int actual, int total) throws IOException
    {
        long end = samples(frames + total, fps);
        if (end > (Integer.MAX_VALUE - 44) / 4) throw new IOException("Export exceeds BBS WAV size limit");
        long start = samples(frames, fps);
        long bytes = 4 * (samples(frames + Math.min(actual, total), fps) - start);
        try (var out = new RandomAccessFile(file.toFile(), "rw"))
        {
            out.seek(44 + 4 * start);
            if (mix != null && bytes > 0)
            {
                try (var in = Files.newInputStream(mix))
                {
                    // Only accepts 48 kHz stereo PCM produced by MinecraftSoundMixer.
                    in.skipNBytes(44);
                    byte[] buf = new byte[65536];
                    while (bytes > 0)
                    {
                        int n = in.read(buf, 0, (int) Math.min(bytes, buf.length));
                        if (n < 0) break;
                        out.write(buf, 0, n);
                        bytes -= n;
                    }
                    audible = true;
                }
            }
            // Materialize silence for a silent film, a short audio tail or an intentional hold.
            byte[] zeros = new byte[16384];
            long remaining = 44 + 4 * end - out.getFilePointer();
            while (remaining > 0)
            {
                int n = (int) Math.min(remaining, zeros.length);
                out.write(zeros, 0, n);
                remaining -= n;
            }
        }
        frames += total;
    }

    boolean finish(long expected) throws IOException
    {
        if (!audible) return false;
        if (expected != frames) throw new IOException("Audio/video frame count mismatch");
        var header = new ByteArrayOutputStream();
        WaveWriter.writeHeader(header, 2, 48000, 16, Math.toIntExact(samples(frames, fps) * 4));
        try (var out = new RandomAccessFile(file.toFile(), "rw")) { out.write(header.toByteArray()); }
        return true;
    }
}
