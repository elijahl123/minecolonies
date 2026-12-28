package com.ldtteam.shim.client;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.oit.OitStage;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/**
 * Base snippets for custom pipelines. Vanilla made its own ones private or inlined them in 26.4.
 */
public final class PipelineSnippets
{
    private static final RenderPipeline.Snippet MATRICES_FOG = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
        .withBindGroupLayout(BindGroupLayouts.PROJECTION)
        .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
        .withBindGroupLayout(BindGroupLayouts.FOG)
        .buildSnippet();

    /** Lines with a width, opaque. */
    public static final RenderPipeline.Snippet LINES = RenderPipeline.builder(MATRICES_FOG)
        .withVertexShader("core/rendertype_lines")
        .withFragmentShader("core/rendertype_lines")
        .withCull(false)
        .withVertexBinding(0, DefaultVertexFormat.POSITION_COLOR_NORMAL_LINE_WIDTH)
        .withPrimitiveTopology(PrimitiveTopology.LINES)
        .withColorTargetState(ColorTargetState.DEFAULT)
        .withDepthStencilState(DepthStencilState.DEFAULT)
        .buildSnippet();

    /** Position + color, translucent, no depth write. */
    public static final RenderPipeline.Snippet DEBUG_FILLED = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
        .withBindGroupLayout(BindGroupLayouts.PROJECTION)
        .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
        .withVertexShader("core/position_color")
        .withFragmentShader("core/position_color")
        .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
        .withVertexBinding(0, DefaultVertexFormat.POSITION_COLOR)
        .withPrimitiveTopology(PrimitiveTopology.QUADS)
        .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false))
        .withCull(false)
        .buildSnippet();

    /** Position + color base of the order independent transparency passes, see {@link #oitPipelines}. */
    public static final RenderPipeline.Snippet OIT_DEBUG_FILLED = RenderPipeline.builder()
        .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
        .withVertexShader("core/position_color")
        .withFragmentShader("core/position_color")
        .withVertexBinding(0, DefaultVertexFormat.POSITION_COLOR)
        .withPrimitiveTopology(PrimitiveTopology.QUADS)
        .withCull(false)
        .buildSnippet();

    /** Entity shader, opaque. Users have to add the overlay sampler ({@link BindGroupLayouts#SAMPLER1}). */
    public static final RenderPipeline.Snippet ENTITY = RenderPipeline.builder(MATRICES_FOG)
        .withVertexShader("core/entity")
        .withFragmentShader("core/entity")
        .withVertexBinding(0, DefaultVertexFormat.ENTITY)
        .withPrimitiveTopology(PrimitiveTopology.QUADS)
        .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
        .withBindGroupLayout(BindGroupLayouts.LIGHTING)
        .withBindGroupLayout(BindGroupLayouts.SAMPLER2)
        .withColorTargetState(ColorTargetState.DEFAULT)
        .withDepthStencilState(DepthStencilState.DEFAULT)
        .buildSnippet();

    /** Block shader, opaque. */
    public static final RenderPipeline.Snippet BLOCK = RenderPipeline.builder(MATRICES_FOG)
        .withVertexShader("core/block")
        .withFragmentShader("core/block")
        .withVertexBinding(0, DefaultVertexFormat.BLOCK)
        .withPrimitiveTopology(PrimitiveTopology.QUADS)
        .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
        .withBindGroupLayout(BindGroupLayouts.SAMPLER2)
        .withColorTargetState(ColorTargetState.DEFAULT)
        .withDepthStencilState(DepthStencilState.DEFAULT)
        .buildSnippet();

    /** Position + color gui elements, translucent. */
    public static final RenderPipeline.Snippet GUI = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
        .withBindGroupLayout(BindGroupLayouts.PROJECTION)
        .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
        .withVertexShader("core/gui")
        .withFragmentShader("core/gui")
        .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
        .withVertexBinding(0, DefaultVertexFormat.POSITION_COLOR)
        .withPrimitiveTopology(PrimitiveTopology.QUADS)
        .buildSnippet();

    /** Position + texture + color gui elements, translucent. */
    public static final RenderPipeline.Snippet GUI_TEXTURED = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
        .withBindGroupLayout(BindGroupLayouts.PROJECTION)
        .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
        .withVertexShader("core/position_tex_color")
        .withFragmentShader("core/position_tex_color")
        .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
        .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
        .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_COLOR)
        .withPrimitiveTopology(PrimitiveTopology.QUADS)
        .buildSnippet();

    private PipelineSnippets()
    {
        throw new IllegalStateException("Utility class");
    }

    /**
     * Builds the pipeline lookup of a translucent render type that supports order independent transparency.
     *
     * @param location  location of the pipelines, the stage name is appended for the OIT ones.
     * @param nonOit    pipeline used when improved transparency is off.
     * @param oitBase   base of the OIT pipelines.
     * @param depthTest whether the OIT passes test depth.
     * @return pipeline for given stage, null stage being the plain translucent pass.
     */
    public static Function<@Nullable OitStage, RenderPipeline> oitPipelines(final Identifier location,
        final RenderPipeline nonOit,
        final RenderPipeline.Snippet oitBase,
        final boolean depthTest)
    {
        final Map<OitStage, RenderPipeline> pipelines = new EnumMap<>(OitStage.class);
        for (final OitStage stage : OitStage.values())
        {
            final RenderPipeline.Snippet stageSnippet = switch (stage)
            {
                case DEPTH_BOUNDS -> RenderPipelines.OIT_DEPTH_BOUNDS_SNIPPET;
                case TRANSMITTANCE -> RenderPipelines.OIT_TRANSMITTANCE_SNIPPET;
                case ACCUMULATE -> RenderPipelines.OIT_ACCUMULATE_SNIPPET;
            };
            final RenderPipeline.Builder builder = RenderPipeline.builder(oitBase, stageSnippet)
                .withLocation(location.withSuffix("_oit_" + stage.name().toLowerCase(java.util.Locale.ROOT)));
            if (!depthTest)
            {
                builder.withDepthStencilState(Optional.empty());
            }
            pipelines.put(stage, builder.build());
        }
        return stage -> stage == null ? nonOit : pipelines.get(stage);
    }
}
