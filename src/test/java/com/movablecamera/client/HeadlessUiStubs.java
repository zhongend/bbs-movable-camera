package com.movablecamera.client;

/**
 * Pure-Java helper targets used by {@link HeadlessUiLauncher}'s test-only bytecode stubs.
 * Kept free of Minecraft types so any class loader can resolve signatures cleanly.
 */
public final class HeadlessUiStubs
{
    private HeadlessUiStubs()
    {}

    public static int strWidth(String s)
    {
        return s == null ? 0 : s.length() * 6;
    }

    public static java.util.List wrapLines()
    {
        return java.util.Collections.singletonList(net.minecraft.text.OrderedText.empty());
    }
}
