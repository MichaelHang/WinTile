package com.wintile.app.data.db

import androidx.room.TypeConverter
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

// ============================================================
// Room type converters: List<Int> / List<String> ↔ JSON text
// ============================================================

class Converters {
    private val json = Json

    @TypeConverter
    fun intListToJson(value: List<Int>?): String =
        json.encodeToString(ListSerializer(Int.serializer()), value ?: emptyList())

    @TypeConverter
    fun jsonToIntList(value: String): List<Int> =
        if (value.isBlank()) emptyList()
        else json.decodeFromString(ListSerializer(Int.serializer()), value)

    @TypeConverter
    fun stringListToJson(value: List<String>?): String =
        json.encodeToString(ListSerializer(String.serializer()), value ?: emptyList())

    @TypeConverter
    fun jsonToStringList(value: String): List<String> =
        if (value.isBlank()) emptyList()
        else json.decodeFromString(ListSerializer(String.serializer()), value)
}
