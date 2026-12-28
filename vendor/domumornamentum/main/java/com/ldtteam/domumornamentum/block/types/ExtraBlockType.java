package com.ldtteam.domumornamentum.block.types;

import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.resources.ResourceKey;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Creates special blocks for shingles and timberframes.
 */
public enum ExtraBlockType implements StringRepresentable
{
    BLACK_BRICK(DyeColor.BLACK, Items.BRICK, BlockSoundSets.STONE, ExtraBlockCategory.BRICK),
    BLUE_BRICK(DyeColor.BLUE, Items.BRICK, BlockSoundSets.STONE, ExtraBlockCategory.BRICK),
    BLUE_SLATE(DyeColor.BLUE, Items.COBBLESTONE, BlockSoundSets.STONE, ExtraBlockCategory.SLATE),
    BROWN_BRICK(DyeColor.BROWN, Items.BRICK, BlockSoundSets.STONE, ExtraBlockCategory.BRICK),
    BASE_BRICK(null, Items.BRICK, BlockSoundSets.STONE, ExtraBlockCategory.BRICK),
    CYAN_BRICK(DyeColor.CYAN, Items.BRICK, BlockSoundSets.STONE, ExtraBlockCategory.BRICK),
    GRAY_BRICK(DyeColor.GRAY, Items.BRICK, BlockSoundSets.STONE, ExtraBlockCategory.BRICK),
    GREEN_BRICK(DyeColor.GREEN, Items.BRICK, BlockSoundSets.STONE, ExtraBlockCategory.BRICK),
    GREEN_SLATE(DyeColor.GREEN, Items.COBBLESTONE, BlockSoundSets.STONE, ExtraBlockCategory.SLATE),
    LIGHT_BLUE_BRICK(DyeColor.LIGHT_BLUE, Items.BRICK, BlockSoundSets.STONE, ExtraBlockCategory.BRICK),
    LIGHT_GRAY_BRICK(DyeColor.LIGHT_GRAY, Items.BRICK, BlockSoundSets.STONE, ExtraBlockCategory.BRICK),
    LIME_BRICK(DyeColor.LIME, Items.BRICK, BlockSoundSets.STONE, ExtraBlockCategory.BRICK),
    MAGENTA_BRICK(DyeColor.MAGENTA, Items.BRICK, BlockSoundSets.STONE, ExtraBlockCategory.BRICK),
    MOSS_SLATE(null, Items.MOSSY_COBBLESTONE, BlockSoundSets.STONE, ExtraBlockCategory.SLATE),
    ORANGE_BRICK(DyeColor.ORANGE, Items.BRICK, BlockSoundSets.STONE, ExtraBlockCategory.BRICK),
    PINK_BRICK(DyeColor.PINK, Items.BRICK, BlockSoundSets.STONE, ExtraBlockCategory.BRICK),
    PURPLE_BRICK(DyeColor.PURPLE, Items.BRICK, BlockSoundSets.STONE, ExtraBlockCategory.BRICK),
    PURPLE_SLATE(DyeColor.PURPLE, Items.COBBLESTONE, BlockSoundSets.STONE, ExtraBlockCategory.SLATE),
    RED_BRICK(DyeColor.RED, Items.BRICK, BlockSoundSets.STONE, ExtraBlockCategory.BRICK),
    BASE_SLATE(null, Items.COBBLESTONE, BlockSoundSets.STONE, ExtraBlockCategory.SLATE),
    BASE_THATCHED(null, Items.WHEAT, BlockSoundSets.GRASS, ExtraBlockCategory.THATCHED),
    WHITE_BRICK(DyeColor.WHITE, Items.BRICK, BlockSoundSets.STONE, ExtraBlockCategory.BRICK),
    YELLOW_BRICK(DyeColor.YELLOW, Items.BRICK, BlockSoundSets.STONE, ExtraBlockCategory.BRICK),
    BASE_PAPER(null, Items.PAPER, BlockSoundSets.WOOL, ExtraBlockCategory.PAPER),
    BASE_CACTUS(null, Items.CACTUS, BlockSoundSets.WOOD, ExtraBlockCategory.CACTUS),
    GREEN_CACTUS(DyeColor.GREEN, Items.CACTUS, BlockSoundSets.WOOD, ExtraBlockCategory.CACTUS),
    LIGHT_PAPER(DyeColor.WHITE, Items.PAPER, BlockSoundSets.WOOL, ExtraBlockCategory.PAPER, true);

    private final DyeColor           color;
    private final Item               material;
    private final ResourceKey<BlockSoundSet>          soundType;
    private final ExtraBlockCategory category;

    private final boolean isTranslucent;

    ExtraBlockType(final DyeColor color, final Item material, final ResourceKey<BlockSoundSet> soundType, final ExtraBlockCategory category, final boolean isTranslucent)
    {
        this.color = color;
        this.material = material;
        this.soundType = soundType;
        this.category = category;
        this.isTranslucent = isTranslucent;
    }

    ExtraBlockType(final DyeColor color, final Item material, final ResourceKey<BlockSoundSet> soundType, final ExtraBlockCategory category)
    {
        this.color = color;
        this.material = material;
        this.soundType = soundType;
        this.category = category;
        this.isTranslucent = false;
    }

    @NotNull
    @Override
    public String getSerializedName()
    {
        return (this.color == null ? "" : this.color.getSerializedName() + "_") + BuiltInRegistries.ITEM.getKey(this.material).getPath() + "_extra";
    }

    @Nullable
    public DyeColor getColor()
    {
        return this.color;
    }

    public Item getMaterial()
    {
        return this.material;
    }

    public ResourceKey<BlockSoundSet> getSoundType()
    {
        return this.soundType;
    }

    public ExtraBlockCategory getCategory()
    {
        return category;
    }

    /**
     * Check if of translucent rendertype.
     *
     * @return the render type.
     */
    public boolean isTranslucent()
    {
        return this.isTranslucent;
    }

    /**
     * Adjust block properties depending on the type.
     * @param properties the current base properties.
     * @return the adjusted properties if necessary.
     */
    public BlockBehaviour.Properties adjustProperties(final BlockBehaviour.Properties properties)
    {
        if (this.isTranslucent)
        {
            properties.noCollision();
        }
        return properties;
    }
}
