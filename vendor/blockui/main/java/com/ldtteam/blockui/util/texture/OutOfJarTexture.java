package com.ldtteam.blockui.util.texture;

import com.ldtteam.blockui.util.resloc.OutOfJarResourceLocation;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.client.renderer.texture.TextureHandle;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.texture.TextureProvider2d;
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection;
import net.minecraft.client.resources.metadata.texture.TextureMetadataSection;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.NoSuchFileException;

/**
 * Loads textures of {@link OutOfJarResourceLocation}s.
 */
public class OutOfJarTexture extends TextureProvider2d
{
    private static final Logger LOGGER = LoggerFactory.getLogger(OutOfJarTexture.class);

    protected final OutOfJarResourceLocation resourceLocation;

    public OutOfJarTexture(final OutOfJarResourceLocation resourceLocation)
    {
        this.resourceLocation = resourceLocation;
    }

    @Override
    public TextureContents prepareState(final ResourceManager resourceManager, final Identifier identifier) throws IOException
    {
        final Resource resource = OutOfJarResourceLocation.getResourceHandle(resourceLocation, resourceManager);

        // redirect to sprite
        if (resource.metadata().getSection(AnimationMetadataSection.TYPE).isPresent())
        {
            // anything but a missing file would abort the whole resource reload, so take the missing texture path
            LOGGER.error("Animated textures without a texture atlas are not supported since 26.1: {}", resourceLocation);
            return missingState();
        }

        final TextureMetadataSection textureMeta = resource.metadata().getSection(TextureMetadataSection.TYPE).orElse(null);
        final NativeImage nativeImage;

        try (var is = resource.open())
        {
            nativeImage = NativeImage.read(is);
        }
        catch (final NoSuchFileException e)
        {
            // rethrow to java.io since vanilla stupid
            throw new FileNotFoundException(e.getMessage());
        }
        return new TextureContents(nativeImage, textureMeta);
    }

    public static TextureHandle assertLoadedDefaultManagers(final Identifier resLoc)
    {
        return assertLoaded(resLoc, Minecraft.getInstance().getTextureManager());
    }

    /**
     * Checks whether given resLoc should be loaded into given textureManager as outOfJar or sprite texture
     *
     * @return valid texture instance (including missing texture)
     */
    public static TextureHandle assertLoaded(final Identifier resLoc, final TextureManager textureManager)
    {
        // if not out-of-jar use normal vanilla systems
        if (resLoc instanceof final OutOfJarResourceLocation outOfJarResLoc && !IsOurTexture.isOur(textureManager, resLoc))
        {
            IsOurTexture.register(textureManager, resLoc, new OutOfJarTexture(outOfJarResLoc));
        }

        return textureManager.getTexture(resLoc); // this causes texture to load
    }
}
