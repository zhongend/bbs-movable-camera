package com.movablecamera.preset;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;

/**
 * Content-aware source marker for files imported from the addon's {@code imports/} folder.
 * Replaces path-only deduplication: identity is (relative path + SHA-256 of file bytes), and the
 * marker records whether the source file has actually been archived into {@code imports/imported/}.
 *
 * <p>Format: {@code imports: <relKey>|sha256=<hex>|state=<archived|pending>}. Legacy markers without
 * the suffix ({@code imports: <relKey>}) are recognized and upgraded.</p>
 */
public final class ImportSourceMarker
{
    private static final String PREFIX = "imports: ";

    public final String relativePath;
    public final String contentHash;
    public final boolean archived;
    public final boolean legacy;

    private ImportSourceMarker(String relativePath, String contentHash, boolean archived, boolean legacy)
    {
        this.relativePath = relativePath;
        this.contentHash = contentHash;
        this.archived = archived;
        this.legacy = legacy;
    }

    public static ImportSourceMarker of(String relativePath, String contentHash, boolean archived)
    {
        return new ImportSourceMarker(relativePath, contentHash == null ? "" : contentHash.toLowerCase(Locale.ROOT), archived, false);
    }

    public String encode()
    {
        String state = this.archived ? "archived" : "pending";

        return PREFIX + this.relativePath + "|sha256=" + this.contentHash + "|state=" + state;
    }

    /** Parses a source string; returns null for non-import source strings (e.g. BBS preset markers). */
    public static ImportSourceMarker parse(String source)
    {
        if (source == null || !source.startsWith(PREFIX))
        {
            return null;
        }

        String body = source.substring(PREFIX.length());
        String[] parts = body.split("\\|", -1);
        String rel = parts.length > 0 ? parts[0] : "";
        String hash = null;
        Boolean archived = null;

        for (int i = 1; i < parts.length; i++)
        {
            String p = parts[i];

            if (p.startsWith("sha256="))
            {
                hash = p.substring("sha256=".length()).toLowerCase(Locale.ROOT);
            }
            else if (p.startsWith("state="))
            {
                archived = "archived".equals(p.substring("state=".length()));
            }
        }

        if (hash == null || archived == null)
        {
            /* Legacy marker written only when archiving failed previously. */
            return new ImportSourceMarker(rel, null, false, true);
        }

        return new ImportSourceMarker(rel, hash, archived, false);
    }

    /**
     * Whether an existing entry with this marker corresponds to the file now found at
     * {@code relKey} with bytes hashing to {@code fileHash}: same relative path AND same content
     * hash (legacy hashless markers match path once so they are archived without duplicating).
     */
    public boolean matches(String relKey, String fileHash)
    {
        if (relKey == null || !relKey.equals(this.relativePath))
        {
            return false;
        }

        if (this.legacy || this.contentHash == null || this.contentHash.isEmpty())
        {
            return true;
        }

        return fileHash != null && this.contentHash.equalsIgnoreCase(fileHash);
    }

    /** SHA-256 hex digest of file contents. */
    public static String sha256Hex(File file) throws IOException
    {
        MessageDigest digest;

        try
        {
            digest = MessageDigest.getInstance("SHA-256");
        }
        catch (NoSuchAlgorithmException e)
        {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }

        byte[] buffer = new byte[8192];

        try (InputStream in = Files.newInputStream(file.toPath()))
        {
            int read;

            while ((read = in.read(buffer)) != -1)
            {
                digest.update(buffer, 0, read);
            }
        }

        byte[] hash = digest.digest();
        StringBuilder sb = new StringBuilder(hash.length * 2);

        for (byte b : hash)
        {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }

        return sb.toString();
    }
}
