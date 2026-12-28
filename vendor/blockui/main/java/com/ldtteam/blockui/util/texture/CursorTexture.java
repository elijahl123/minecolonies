package com.ldtteam.blockui.util.texture;

import com.ldtteam.blockui.Pane;
import com.ldtteam.blockui.mod.BlockUI;
import com.ldtteam.blockui.util.resloc.OutOfJarResourceLocation;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.NativeImage.Format;
import com.mojang.blaze3d.platform.cursor.CursorType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureHandle;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.texture.TextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.metadata.MetadataSectionType;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.lwjgl.sdl.SDLMouse;
import org.lwjgl.sdl.SDLSurface;
import org.lwjgl.sdl.SDL_Surface;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.io.IOException;
import java.nio.file.Path;

/**
 * Used for textured cursors.
 *
 * @see Pane#setCursor(CursorType)
 */
public class CursorTexture implements TextureProvider<CursorTexture.CursorContents, CursorTexture.CursorHandle>
{
    private static final Logger LOGGER = LoggerFactory.getLogger(CursorTexture.class);

    private final Identifier resLoc;

    public CursorTexture(final Identifier resLoc)
    {
        this.resLoc = resLoc;
    }

    /**
     * Registers given texture as cursor if needed.
     *
     * @return true if it was not a cursor before
     */
    public static boolean assertRegistered(final Identifier resLoc, final TextureManager textureManager)
    {
        if (IsOurTexture.getProvider(textureManager, resLoc) instanceof CursorTexture)
        {
            return false;
        }
        IsOurTexture.register(textureManager, resLoc, new CursorTexture(resLoc));
        return true;
    }

    @Override
    public CursorContents prepareState(final ResourceManager resourceManager, final Identifier identifier) throws IOException
    {
        final Resource resource = OutOfJarResourceLocation.getResourceHandle(resLoc, resourceManager);
        final NativeImage nativeImage;
        try (var is = resource.open())
        {
            nativeImage = NativeImage.read(is);
        }
        if (nativeImage.format() != Format.RGBA)
        {
            LOGGER.error("Cannot load texture for cursor as it is not in RGBA format, resource location: " + resLoc);

            nativeImage.close();
            return missingState();
        }

        return new CursorContents(nativeImage,
            resource.metadata().getSection(CursorMetadataSection.TYPE).orElse(CursorMetadataSection.EMPTY));
    }

    @Override
    public CursorContents missingState()
    {
        return new CursorContents(MissingTextureAtlasSprite.generateMissingImage(), CursorMetadataSection.EMPTY);
    }

    @Override
    public CursorHandle createTexture(final CursorContents contents, final Identifier identifier)
    {
        RenderSystem.assertOnRenderThread();

        final NativeImage nativeImage = contents.image();
        long cursorAddress = 0;

        // 26.3 uses SDL3: build a surface over the RGBA pixels (same pixel format as vanilla window icons)
        final SDL_Surface surface = SDLSurface.SDL_CreateSurfaceFrom(nativeImage.getWidth(),
            nativeImage.getHeight(),
            376840196,
            nativeImage.getPixelBytes(),
            nativeImage.getWidth() * 4);
        if (surface != null)
        {
            cursorAddress = SDLMouse.SDL_CreateColorCursor(surface, contents.metadata().hotspotX(), contents.metadata().hotspotY());
            SDLSurface.SDL_DestroySurface(surface);
        }

        if (cursorAddress == 0)
        {
            LOGGER.error("Cannot create textured cursor for resource location: " + resLoc);
        }
        return new CursorHandle(TextureResources.from2dImage(resLoc::toString, nativeImage), cursorAddress);
    }

    @Override
    public void dumpContents(final Identifier identifier, final Path outputDirectory, final CursorHandle texture)
    {
        texture.resources().dumpContents(identifier, outputDirectory);
    }

    @Override
    public void releaseTexture(final CursorHandle texture)
    {
        RenderSystem.assertOnRenderThread();
        if (texture.cursorAddress() != 0)
        {
            SDLMouse.SDL_DestroyCursor(texture.cursorAddress());
        }
        texture.resources().close();
    }

    /**
     * Loaded cursor image.
     */
    public record CursorContents(NativeImage image, CursorMetadataSection metadata) implements TextureProvider.IntermediaryResources
    {
        @Override
        public void close()
        {
            image.close();
        }
    }

    /**
     * Uploaded cursor image together with the SDL cursor made from it.
     *
     * @param cursorAddress SDL cursor, 0 if it could not be created
     */
    public record CursorHandle(TextureResources resources, long cursorAddress) implements TextureHandle
    {
        @Override
        public GpuTextureView textureView()
        {
            return resources.textureView();
        }

        @Override
        public GpuSampler sampler()
        {
            return resources.sampler();
        }
    }

    public static record CursorMetadataSection(int hotspotX, int hotspotY)
    {
        public static final CursorMetadataSection EMPTY = new CursorMetadataSection(0, 0);

        public static final Codec<CursorMetadataSection> CODEC = RecordCodecBuilder.create(builder -> builder
            .group(Codec.INT.optionalFieldOf("hotspot.x", 0).forGetter(CursorMetadataSection::hotspotX),
                Codec.INT.optionalFieldOf("hotspot.y", 0).forGetter(CursorMetadataSection::hotspotY))
            .apply(builder, CursorMetadataSection::new));

        public static final MetadataSectionType<CursorMetadataSection> TYPE =
            new MetadataSectionType<>("ldtteam." + BlockUI.MOD_ID + ".cursor", CODEC);
    }
}
