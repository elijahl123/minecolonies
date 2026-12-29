package com.minecolonies.core.colony.buildings.workerbuildings;

import com.ldtteam.blockui.views.BOWindow;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildingextensions.IBuildingExtension;
import com.minecolonies.api.colony.buildingextensions.registry.BuildingExtensionRegistries;
import com.minecolonies.api.colony.buildings.modules.settings.ISettingKey;
import com.minecolonies.api.colony.jobs.registry.JobEntry;
import com.minecolonies.api.crafting.GenericRecipe;
import com.minecolonies.api.crafting.IGenericRecipe;
import com.minecolonies.api.equipment.ModEquipmentTypes;
import com.minecolonies.api.util.BlockPosUtil;
import com.minecolonies.api.util.CraftingUtils;
import com.minecolonies.api.util.ItemStackUtils;
import com.minecolonies.api.util.OptionalPredicate;
import com.minecolonies.core.blocks.MinecoloniesCropBlock;
import com.minecolonies.core.client.gui.modules.building.FarmFieldsModuleWindow;
import com.minecolonies.core.colony.buildingextensions.FarmField;
import com.minecolonies.core.colony.buildings.AbstractBuilding;
import com.minecolonies.core.colony.buildings.modules.AbstractCraftingBuildingModule;
import com.minecolonies.core.colony.buildings.modules.BuildingExtensionsModule;
import com.minecolonies.core.colony.buildings.modules.settings.BoolSetting;
import com.minecolonies.core.colony.buildings.modules.settings.SettingKey;
import com.minecolonies.core.colony.buildings.moduleviews.FieldsModuleView;
import com.minecolonies.core.items.ItemCrop;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import com.minecolonies.api.util.Tuple;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.storage.loot.LootTable;
import com.ldtteam.shim.api.distmarker.Dist;
import com.ldtteam.shim.api.distmarker.OnlyIn;
import com.ldtteam.shim.neoforge.common.Tags;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.StreamSupport;

import static com.minecolonies.api.util.constant.EquipmentLevelConstants.TOOL_LEVEL_WOOD_OR_GOLD;
import static com.minecolonies.api.util.constant.NbtTagConstants.*;
import static com.minecolonies.api.util.constant.TagConstants.CRAFTING_FARMER;
import static com.minecolonies.api.util.constant.TranslationConstants.PARTIAL_JEI_INFO;
import static com.minecolonies.api.util.constant.translation.GuiTranslationConstants.FIELD_LIST_FARMER_NO_SEED;

/**
 * Class which handles the farmer building.
 */
public class BuildingFarmer extends AbstractBuilding
{
    /**
     * The beekeeper mode.
     */
    public static final ISettingKey<BoolSetting> FERTILIZE =
      new SettingKey<>(BoolSetting.class, Identifier.fromNamespaceAndPath(com.minecolonies.api.util.constant.Constants.MOD_ID, "fertilize"));

    /**
     * Descriptive string of the profession.
     */
    private static final String FARMER = "farmer";

    /**
     * The maximum building level of the hut.
     */
    private static final int MAX_BUILDING_LEVEL = 5;

    /**
     * Tags to store the progress of each farmer.
     */
    private static final String TAG_FIELD_PROGRESS = "fieldprogress";
    private static final String TAG_FARMER_ID      = "farmer";

    /**
     * How far each farmer is on their field, by citizen id.
     */
    private final Map<Integer, FieldProgress> fieldProgress = new HashMap<>();

    /**
     * The progress of a save from before a farm could have several farmers. The first farmer who asks continues there.
     */
    @Nullable
    private FieldProgress unclaimedProgress;

    /**
     * Public constructor which instantiates the building.
     *
     * @param c the colony the building is in.
     * @param l the position it has been placed (it's id).
     */
    public BuildingFarmer(final IColony c, final BlockPos l)
    {
        super(c, l);
        keepX.put(itemStack -> ItemStackUtils.hasEquipmentLevel(itemStack, ModEquipmentTypes.hoe.get(), TOOL_LEVEL_WOOD_OR_GOLD, getMaxEquipmentLevel()), new Tuple<>(1, true));
        keepX.put(itemStack -> ItemStackUtils.hasEquipmentLevel(itemStack, ModEquipmentTypes.axe.get(), TOOL_LEVEL_WOOD_OR_GOLD, getMaxEquipmentLevel()), new Tuple<>(1, true));
    }

    @Override
    public boolean canBeGathered()
    {
        // Normal crafters are only gatherable when they have a task, i.e. while producing stuff.
        // BUT, the farmer both gathers and crafts things now, like the lumberjack
        return true;
    }

    /**
     * Override this method if you want to keep an amount of items in inventory. When the inventory is full, everything get's dumped into the building chest. But you can use this
     * method to hold some stacks back.
     *
     * @return a map of objects which should be kept.
     */
    @Override
    public Map<Predicate<ItemStack>, Tuple<Integer, Boolean>> getRequiredItemsAndAmount()
    {
        final Map<Predicate<ItemStack>, Tuple<Integer, Boolean>> toKeep = new HashMap<>(super.getRequiredItemsAndAmount());
        for (BuildingExtensionsModule module : getModulesByType(BuildingExtensionsModule.class))
        {
            for (final IBuildingExtension extension : module.getOwnedExtensions())
            {
                if (extension instanceof FarmField farmField && !farmField.getSeed().isEmpty())
                {
                    toKeep.put(stack -> ItemStack.isSameItem(farmField.getSeed(), stack), new Tuple<>(64, true));
                }
            }
        }
        return toKeep;
    }

    @Override
    public boolean canEat(final ItemStack stack)
    {
        for (BuildingExtensionsModule module : getModulesByType(BuildingExtensionsModule.class))
        {
            for (final IBuildingExtension field : module.getOwnedExtensions())
            {
                if (field instanceof FarmField farmField && !farmField.getSeed().isEmpty() && ItemStackUtils.compareItemStacksIgnoreStackSize(farmField.getSeed(), stack))
                {
                    return false;
                }
            }
        }

        if (stack.getItem() == Items.WHEAT)
        {
            return false;
        }
        return super.canEat(stack);
    }

    @Override
    public int getMaxBuildingLevel()
    {
        return MAX_BUILDING_LEVEL;
    }

    @NotNull
    @Override
    public String getSchematicName()
    {
        return FARMER;
    }

    /**
     * Getter for request fertilizer
     */
    public boolean requestFertilizer()
    {
        return getSetting(FERTILIZE).getValue();
    }

    /**
     * Get how far a farmer is on their field.
     *
     * @param farmer the farmer.
     * @return the progress, which the farmer updates while working.
     */
    @NotNull
    public FieldProgress getFieldProgress(@NotNull final ICitizenData farmer)
    {
        final FieldProgress progress = fieldProgress.get(farmer.getId());
        if (progress != null)
        {
            return progress;
        }

        fieldProgress.keySet().removeIf(id -> getAllAssignedCitizen().stream().noneMatch(citizen -> citizen.getId() == id));
        final FieldProgress newProgress = unclaimedProgress == null ? new FieldProgress() : unclaimedProgress;
        unclaimedProgress = null;
        fieldProgress.put(farmer.getId(), newProgress);
        return newProgress;
    }

    @Override
    public CompoundTag serializeNBT(final HolderLookup.Provider provider)
    {
        final CompoundTag compoundTag = super.serializeNBT(provider);
        if (unclaimedProgress != null)
        {
            unclaimedProgress.write(compoundTag);
        }
        final ListTag progressTag = new ListTag();
        for (final Map.Entry<Integer, FieldProgress> entry : fieldProgress.entrySet())
        {
            final CompoundTag tag = new CompoundTag();
            tag.putInt(TAG_FARMER_ID, entry.getKey());
            entry.getValue().write(tag);
            progressTag.add(tag);
        }
        compoundTag.put(TAG_FIELD_PROGRESS, progressTag);
        return compoundTag;
    }

    @Override
    public void deserializeNBT(final HolderLookup.Provider provider, final CompoundTag compound)
    {
        super.deserializeNBT(provider, compound);
        unclaimedProgress = compound.contains(TAG_CELL) ? FieldProgress.read(compound) : null;
        fieldProgress.clear();
        final ListTag progressTag = compound.getListOrEmpty(TAG_FIELD_PROGRESS);
        for (int i = 0; i < progressTag.size(); i++)
        {
            final CompoundTag tag = progressTag.getCompoundOrEmpty(i);
            fieldProgress.put(tag.getIntOr(TAG_FARMER_ID, 0), FieldProgress.read(tag));
        }
    }

    /**
     * How far a farmer is on their field.
     */
    public static final class FieldProgress
    {
        /**
         * The offset to work at relative to the scarecrow.
         */
        @Nullable
        private BlockPos workingOffset;

        /**
         * The previous position which has been worked at.
         */
        @Nullable
        private BlockPos prevPos;

        /**
         * The current index within the current field
         */
        private int cell = -1;

        /**
         * Get the offset to work at relative to the scarecrow.
         *
         * @return the blockpos.
         */
        @Nullable
        public BlockPos getWorkingOffset()
        {
            return workingOffset;
        }

        /**
         * Set the offset to work at relative to the scarecrow.
         *
         * @param blockPos the pos to set.
         */
        public void setWorkingOffset(@Nullable final BlockPos blockPos)
        {
            this.workingOffset = blockPos;
        }

        /**
         * Set the current index within the current field
         *
         * @param i the value to set.
         * @return current value.
         */
        public int setCell(final int i)
        {
            cell = i;
            return cell;
        }

        /**
         * Get the current index within the current field
         *
         * @return current value.
         */
        public int getCell()
        {
            return cell;
        }

        /**
         * Set the previous position which has been worked at.
         *
         * @param position to set.
         */
        public void setPrevPos(@Nullable final BlockPos position)
        {
            this.prevPos = position;
        }

        /**
         * Get the previous position which has been worked at.
         *
         * @return current prev pos.
         */
        @Nullable
        public BlockPos getPrevPos()
        {
            return prevPos;
        }

        private void write(final CompoundTag compound)
        {
            compound.putInt(TAG_CELL, cell);
            if (workingOffset != null)
            {
                BlockPosUtil.write(compound, TAG_WORKING_OFFSET, workingOffset);
            }
            if (prevPos != null)
            {
                BlockPosUtil.write(compound, TAG_PREV_POS, prevPos);
            }
        }

        private static FieldProgress read(final CompoundTag compound)
        {
            final FieldProgress progress = new FieldProgress();
            progress.cell = compound.getIntOr(TAG_CELL, -1);
            if (compound.contains(TAG_WORKING_OFFSET))
            {
                progress.workingOffset = BlockPosUtil.read(compound, TAG_WORKING_OFFSET);
            }
            if (compound.contains(TAG_PREV_POS))
            {
                progress.prevPos = BlockPosUtil.read(compound, TAG_PREV_POS);
            }
            return progress;
        }
    }

    /**
     * Field module implementation for the farmer.
     */
    public static class FarmerFieldsModule extends BuildingExtensionsModule
    {
        @Override
        protected int getMaxExtensionCount()
        {
            return building.getBuildingLevel();
        }

        @Override
        public Class<?> getExpectedExtensionType()
        {
            return FarmField.class;
        }

        @Override
        public @NotNull List<IBuildingExtension> getMatchingExtension(final Predicate<IBuildingExtension> predicateToMatch)
        {
            return building.getColony().getServerBuildingManager().getBuildingExtensions(field -> field.getBuildingExtensionType() == BuildingExtensionRegistries.farmField.get() && predicateToMatch.test(field));
        }

        @Override
        public boolean canAssignExtensionOverride(final IBuildingExtension extension)
        {
            return extension instanceof FarmField farmField && !farmField.getSeed().isEmpty();
        }
    }

    /**
     * Field module view implementation for the farmer.
     */
    public static class FarmerFieldsModuleView extends FieldsModuleView
    {
        @Override
        @net.fabricmc.api.Environment(net.fabricmc.api.EnvType.CLIENT)
        public BOWindow getWindow()
        {
            return new FarmFieldsModuleWindow(this);
        }

        @Override
        public boolean canAssignFieldOverride(final IBuildingExtension field)
        {
            return field instanceof FarmField farmField && !farmField.getSeed().isEmpty();
        }

        @Override
        protected List<IBuildingExtension> getFieldsInColony()
        {
            return getColony().getClientBuildingManager().getBuildingExtensions(field -> field.getBuildingExtensionType().equals(BuildingExtensionRegistries.farmField.get()));
        }

        @Override
        public @Nullable MutableComponent getFieldWarningTooltip(final IBuildingExtension field)
        {
            MutableComponent result = super.getFieldWarningTooltip(field);
            if (result != null)
            {
                return result;
            }

            if (field instanceof FarmField farmField && farmField.getSeed().isEmpty())
            {
                return Component.translatableEscape(FIELD_LIST_FARMER_NO_SEED);
            }

            return null;
        }
    }

    public static class CraftingModule extends AbstractCraftingBuildingModule.Crafting
    {
        /**
         * Create a new module.
         *
         * @param jobEntry the entry of the job.
         */
        public CraftingModule(final JobEntry jobEntry)
        {
            super(jobEntry);
        }

        @NotNull
        @Override
        public OptionalPredicate<ItemStack> getIngredientValidator()
        {
            return CraftingUtils.getIngredientValidatorBasedOnTags(CRAFTING_FARMER)
                     .combine(super.getIngredientValidator());
        }

        @Override
        public boolean isRecipeCompatible(@NotNull final IGenericRecipe recipe)
        {
            if (!super.isRecipeCompatible(recipe))
            {
                return false;
            }
            return CraftingUtils.isRecipeCompatibleBasedOnTags(recipe, CRAFTING_FARMER).orElse(false);
        }

        @NotNull
        @Override
        public List<IGenericRecipe> getAdditionalRecipesForDisplayPurposesOnly(@NotNull Level world)
        {
            List<IGenericRecipe> recipes = new ArrayList<>(super.getAdditionalRecipesForDisplayPurposesOnly(world));
            for (final ItemStack stack : IColonyManager.getInstance().getCompatibilityManager().getListOfAllItems())
            {
                if (stack.getItem() instanceof ItemCrop cropItem && cropItem.getBlock() instanceof MinecoloniesCropBlock crop)
                {
                    // MineColonies crop
                    final TagKey<Biome> preferredBiome = crop.getPreferredBiome();
                    final Supplier<List<Component>> restrictions = preferredBiome == null ? ArrayList::new
                            : () -> provideBiomeList(preferredBiome);

                    recipes.add(GenericRecipe.builder()
                            .withInputs(List.of(List.of(cropItem.getDefaultInstance())))
                            .withIntermediate(crop.getPreferredFarmland())
                            .withLootTable(crop.getLootTable().orElse(null))
                            .withRequiredTool(ModEquipmentTypes.hoe.get())
                            .withRestrictions(restrictions)
                            .build());
                }
                else if (stack.getItem() instanceof BlockItem item && item.getBlock() instanceof CropBlock crop)
                {
                    // regular crop
                    recipes.add(GenericRecipe.builder()
                            .withInputs(List.of(List.of(crop.defaultBlockState().getCloneItemStack(world, BlockPos.ZERO, false))))
                            .withIntermediate(Blocks.FARMLAND)
                            .withLootTable(crop.getLootTable().orElse(null))
                            .withRequiredTool(ModEquipmentTypes.hoe.get())
                            .build());
                }
                else if (stack.is(Tags.Items.SEEDS))
                {
                    // another kind of seed?
                    if (stack.getItem() instanceof BlockItem item && item.getBlock() instanceof StemBlock stem)
                    {
                        recipes.add(GenericRecipe.builder()
                                .withOutput(BuiltInRegistries.BLOCK.getValue(((com.minecolonies.fabric.mixin.colony.StemBlockAccessor) stem).minecolonies$getFruit()))
                                .withInputs(List.of(List.of(stack)))
                                .withIntermediate(Blocks.FARMLAND)
                                .withRequiredTool(ModEquipmentTypes.hoe.get())
                                .build());
                    }
                    else
                    {
                        recipes.add(GenericRecipe.builder()
                                .withInputs(List.of(List.of(stack)))
                                .withIntermediate(Blocks.FARMLAND)
                                .withRequiredTool(ModEquipmentTypes.hoe.get())
                                .build());
                    }
                }
            }
            return recipes;
        }

        @NotNull
        private List<Component> provideBiomeList(@NotNull final TagKey<Biome> preferredBiome)
        {
            final Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || mc.player == null) return List.of();

            final Biome currentBiome = mc.level.getBiome(mc.player.blockPosition()).value();

            final Registry<Biome> biomeRegistry = mc.level.registryAccess().lookupOrThrow(preferredBiome.registry());
            final Object[] biomes = StreamSupport.stream(biomeRegistry.getTagOrEmpty(preferredBiome).spliterator(), false)
                    .map(b -> {
                        final MutableComponent name = Component.translatable(b.unwrapKey().get().identifier().toLanguageKey("biome"));
                        return b.value() == currentBiome ? name.withStyle(ChatFormatting.DARK_GREEN) : name;
                    })
                    .toArray();

            return List.of(Component.translatable(PARTIAL_JEI_INFO + "biomerestriction",
                    Component.translatable(String.join(", ", Collections.nCopies(biomes.length, "%s")), biomes)));
        }

        @NotNull
        @Override
        public List<ResourceKey<LootTable>> getAdditionalLootTables()
        {
            final List<ResourceKey<LootTable>> tables = new ArrayList<>(super.getAdditionalLootTables());
            for (final ItemStack stack : IColonyManager.getInstance().getCompatibilityManager().getListOfAllItems())
            {
                if (stack.getItem() instanceof ItemCrop cropItem && cropItem.getBlock() instanceof MinecoloniesCropBlock crop)
                {
                    crop.getLootTable().ifPresent(tables::add);
                }
                else if (stack.getItem() instanceof BlockItem item && item.getBlock() instanceof CropBlock crop)
                {
                    crop.getLootTable().ifPresent(tables::add);
                }
            }
            return tables;
        }
    }
}
