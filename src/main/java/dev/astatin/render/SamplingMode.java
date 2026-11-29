package dev.astatin.render;

/**
 * Image filtering used when a picture is resampled onto the screen.
 *
 * <p>This is deliberately a client enum rather than Skija's own type: the same
 * layout code also runs on Minecraft's renderer (Android launchers), where
 * referencing a Skija class would fail to load. {@link SkiaBackend} maps these
 * values onto the real Skia sampling options.</p>
 */
public enum SamplingMode {
    /** Bilinear filtering. Used for small UI art such as the brand mark. */
    LINEAR,
    /** Mitchell cubic resampling. Used for large artwork and photographs. */
    MITCHELL
}
