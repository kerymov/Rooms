package com.kerymov.data_core.preferences

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.Serializer
import com.kerymov.data_core.models.PreferencesDto
import com.kerymov.data_core.utils.Crypto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.InputStream
import java.io.OutputStream
import java.util.Base64

class PreferencesSerializer(
    override val defaultValue: PreferencesDto,
    private val crypto: Crypto,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : Serializer<PreferencesDto> {

    override suspend fun readFrom(input: InputStream): PreferencesDto {
        return try {
            val encryptedBytes = withContext(ioDispatcher) {
                input.use { it.readBytes() }
            }
            if (encryptedBytes.isEmpty()) return defaultValue

            val encryptedBytesDecoded = Base64.getDecoder().decode(encryptedBytes)
            val decryptedBytes = crypto.decrypt(encryptedBytesDecoded)
            val json = decryptedBytes.decodeToString()

            Json.decodeFromString(json)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw CorruptionException("Unable to read encrypted preferences", e)
        }
    }

    override suspend fun writeTo(t: PreferencesDto, output: OutputStream) {
        val json = Json.encodeToString(t)
        val bytes = json.toByteArray()
        val encryptedBytes = crypto.encrypt(bytes)
        val encryptedBytesBase64 = Base64.getEncoder().encode(encryptedBytes)

        withContext(ioDispatcher) {
            output.use { it.write(encryptedBytesBase64) }
        }
    }
}