package dev.anilbeesetti.nextplayer.core.datastore.serializer

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.Serializer
import dev.anilbeesetti.nextplayer.core.model.PlayerControlLayout
import dev.anilbeesetti.nextplayer.core.model.PlayerPreferences
import java.io.InputStream
import java.io.OutputStream
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

object PlayerPreferencesSerializer : Serializer<PlayerPreferences> {

    private val jsonFormat = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    override val defaultValue: PlayerPreferences
        get() = PlayerPreferences()

    override suspend fun readFrom(input: InputStream): PlayerPreferences {
        try {
            val rawString = input.readBytes().decodeToString()
            val element = jsonFormat.parseToJsonElement(string = rawString)
            val decoded = jsonFormat.decodeFromJsonElement(
                deserializer = PlayerPreferences.serializer(),
                element = element,
            )
            val jsonObject = element as? JsonObject ?: return decoded
            val migrated = PlayerControlLayout.migrateLegacyPreferences(
                preferences = decoded,
                hasSeekbarTopEndField = "seekbarTopEndControlButtons" in jsonObject,
                hasBottomField = "bottomControlButtons" in jsonObject,
            )
            return when {
                migrated.useMaterialYouControls &&
                    (migrated.useMaterial3ExpressiveControls || migrated.useCinemaControls) ->
                    migrated.copy(
                        useMaterial3ExpressiveControls = false,
                        useCinemaControls = false,
                    )

                migrated.useMaterial3ExpressiveControls && migrated.useCinemaControls ->
                    migrated.copy(useCinemaControls = false)

                else -> migrated
            }
        } catch (exception: SerializationException) {
            throw CorruptionException(
                message = "Cannot read datastore",
                cause = exception,
            )
        } catch (exception: IllegalArgumentException) {
            throw CorruptionException(
                message = "Cannot read datastore",
                cause = exception,
            )
        }
    }

    @Suppress("BlockingMethodInNonBlockingContext")
    override suspend fun writeTo(t: PlayerPreferences, output: OutputStream) {
        output.write(
            jsonFormat.encodeToString(
                serializer = PlayerPreferences.serializer(),
                value = t,
            ).encodeToByteArray(),
        )
    }
}
