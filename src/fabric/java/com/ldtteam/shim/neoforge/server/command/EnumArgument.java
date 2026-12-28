// Adapted from NeoForge 21.1.80 (server/command/EnumArgument.java), licensed under LGPL-2.1. Modified for the MineColonies Fabric shim.
/*
 * Copyright (c) Forge Development LLC and contributors
 * SPDX-License-Identifier: LGPL-2.1-only
 */

package com.ldtteam.shim.neoforge.server.command;

import net.minecraft.network.codec.ByteBufCodecs;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Codec;
import net.minecraft.commands.arguments.SerializableArgument;
import net.minecraft.commands.suggestions.SuggestionContext;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.Dynamic2CommandExceptionType;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import java.util.Arrays;
import java.util.Collection;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.network.chat.Component;

public class EnumArgument<T extends Enum<T>> implements SerializableArgument.ContextFree<T> {
    private static final Codec<EnumArgument<?>> CODEC = Codec.STRING.comapFlatMap(EnumArgument::byClassName, arg -> arg.enumClass.getName());
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static final SerializableArgument.Type<EnumArgument<?>> TYPE = new SerializableArgument.Type(
            CODEC.fieldOf("enum"), ByteBufCodecs.fromCodecTrusted(CODEC));

    private static final Dynamic2CommandExceptionType INVALID_ENUM = new Dynamic2CommandExceptionType(
            (found, constants) -> Component.translatable("commands.neoforge.arguments.enum.invalid", constants, found));
    private final Class<T> enumClass;

    public static <R extends Enum<R>> ArgumentType<R> enumArgument(Class<R> enumClass) {
        return new EnumArgument<>(enumClass).toBrigadier();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static DataResult<EnumArgument<?>> byClassName(final String name) {
        try {
            // Not initialized unless it is an enum: the name can come from a server.
            final Class<?> type = Class.forName(name, false, EnumArgument.class.getClassLoader());
            return type.isEnum() ? DataResult.success(new EnumArgument(type)) : DataResult.error(() -> "Not an enum: " + name);
        } catch (ClassNotFoundException e) {
            return DataResult.error(() -> "Unknown enum: " + name);
        }
    }

    @Override
    @SuppressWarnings({"unchecked", "rawtypes"})
    public SerializableArgument.Type<? extends SerializableArgument.ContextFree<T>> type() {
        return (SerializableArgument.Type) TYPE;
    }

    private EnumArgument(final Class<T> enumClass) {
        this.enumClass = enumClass;
    }

    @Override
    public T parse(final StringReader reader) throws CommandSyntaxException {
        String name = reader.readUnquotedString();
        try {
            return Enum.valueOf(enumClass, name);
        } catch (IllegalArgumentException e) {
            throw INVALID_ENUM.createWithContext(reader, name, Arrays.toString(Arrays.stream(enumClass.getEnumConstants()).map(Enum::name).toArray()));
        }
    }

    @Override
    public CompletableFuture<Suggestions> listSuggestions(final CommandContext<? extends SuggestionContext> context, final SuggestionsBuilder builder) {
        return SuggestionContext.suggest(Stream.of(enumClass.getEnumConstants()).map(Enum::name), builder);
    }

    @Override
    public Collection<String> getExamples() {
        return Stream.of(enumClass.getEnumConstants()).map(Enum::name).collect(Collectors.toList());
    }
}
