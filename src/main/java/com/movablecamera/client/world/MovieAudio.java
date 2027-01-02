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

    void append(Path mix, ExportShot shot) throws IOException
    {
        int total = shot.total();
        long end = samples(frames + total, fps);
        if (end > (Integer.MAX_VALUE - 44) / 4) throw new IOException("Export exceeds BBS WAV size limit");
        long start = samples(frames, fps);
        // A reference image for an immediate freeze is not a frame of sound.
        long length = samples(frames + Math.min(shot.frames(), shot.cut()), fps) - start;
        length = Math.min(length, (shot.end() - shot.start()) * 2400L);
        long bytes = 4 * length;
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
                    long fadeIn = samples(frames + shot.reveal(), fps) - start;
                    long fadeOut = length - (samples(frames + shot.fadeAt(), fps) - start);
                    while (bytes > 0)
                    {
                        int n = in.readNBytes(buf, 0, (int) Math.min(bytes, buf.length));
                        if (n == 0 || n % 4 != 0) throw new EOFException("Incomplete BBS stereo mix");
                        envelope(buf, n, length - bytes / 4, length, shot, fadeIn, fadeOut);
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

    /** Apply the picture's easing to both channels. Even an instantaneous cut
     * gets a 3 ms ramp to remove the discontinuity between unrelated waveforms. */
    private static void envelope(byte[] data, int bytes, long at, long length, ExportShot shot,
                                 long fadeIn, long fadeOut)
    {
        long left = shot.incoming() == null ? 0 : Math.min(length, Math.max(144, fadeIn));
        long right = shot.outgoing() == null ? 0 : Math.min(length, Math.max(144, fadeOut));
        if (at >= left && at + bytes / 4 <= length - right) return;
        for (int i = 0; i < bytes; i += 4, at++)
        {
            float gain = 1;
            if (at < left) gain = ramp(at, left, shot.incoming().smooth());
            if (at >= length - right) gain *= ramp(length - at - 1, right, shot.outgoing().smooth());
            if (gain == 1) continue;
            for (int j = i; j < i + 4; j += 2)
            {
                int value = Math.round(((data[j] & 255) | data[j + 1] << 8) * gain);
                data[j] = (byte) value;
                data[j + 1] = (byte) (value >> 8);
            }
        }
    }

    private static float ramp(long sample, long length, boolean smooth)
    {
        float t = sample / (float) Math.max(1, length - 1);
        return smooth ? t * t * (3F - 2F * t) : t;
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
