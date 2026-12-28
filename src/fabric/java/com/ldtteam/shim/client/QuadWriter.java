package com.ldtteam.shim.client;

import com.mojang.blaze3d.vertex.QuadInstance;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.util.ARGB;
import org.joml.Vector3fc;

/**
 * Writes block and fluid quads into plain vertex consumers. Since 26.4 vanilla only writes them into its packed terrain buffers.
 */
public final class QuadWriter
{
    private QuadWriter()
    {
        throw new IllegalStateException("Utility class");
    }

    /**
     * Writes a block model quad at given offset.
     */
    public static void putBlockQuad(final VertexConsumer consumer, final float x, final float y, final float z, final BakedQuad quad, final QuadInstance instance)
    {
        final int lightEmission = quad.materialInfo().lightEmission();
        for (int vertex = 0; vertex < 4; vertex++)
        {
            putVertex(consumer,
                x,
                y,
                z,
                quad,
                vertex,
                ARGB.scaleRGB(instance.getColor(), instance.getBrightness(vertex)),
                instance.overlayCoords(),
                instance.getLightCoordsWithEmission(vertex, lightEmission));
        }
    }

    /**
     * Writes a fluid quad at given offset. Fluid quads carry no material info.
     *
     * @param brightness directional shade, 0 - 255
     */
    public static void putFluidQuad(final VertexConsumer consumer,
        final float x,
        final float y,
        final float z,
        final BakedQuad quad,
        final int tintColor,
        final int brightness,
        final int lightCoords)
    {
        final int color = ARGB.scaleRGB(tintColor, brightness);
        for (int vertex = 0; vertex < 4; vertex++)
        {
            putVertex(consumer, x, y, z, quad, vertex, color, OverlayTexture.NO_OVERLAY, lightCoords);
        }
    }

    private static void putVertex(final VertexConsumer consumer,
        final float x,
        final float y,
        final float z,
        final BakedQuad quad,
        final int vertex,
        final int color,
        final int overlay,
        final int light)
    {
        final Vector3fc pos = quad.position(vertex);
        final Vector3fc normal = quad.direction().getUnitVec3f();
        final long uv = quad.packedUV(vertex);
        consumer.addVertex(pos.x() + x, pos.y() + y, pos.z() + z, color, UVPair.unpackU(uv), UVPair.unpackV(uv), overlay, light, normal.x(), normal.y(), normal.z());
    }
}
