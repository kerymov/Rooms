package com.kerymov.data_core.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.dataStore
import com.kerymov.data_core.models.PreferencesDto
import com.kerymov.data_core.utils.Crypto
import com.kerymov.data_core.mappers.UserMapper
import com.kerymov.domain_core.model.User
import com.kerymov.domain_core.preferences.Preferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private const val PREFERENCES_NAME = "user-preferences"

private val Context.dataStore: DataStore<PreferencesDto> by dataStore(
    fileName = PREFERENCES_NAME,
    serializer = PreferencesSerializer(PreferencesDto(), Crypto),
    corruptionHandler = ReplaceFileCorruptionHandler { PreferencesDto() }
)

class PreferencesImpl(
    context: Context,
    private val mapper: UserMapper
): Preferences {

    private val dataStore = context.dataStore

    override val user: Flow<User?>
        get() = dataStore.data.map { preferences ->
            preferences.user?.let { mapper.mapToDomain(it) }
        }

    override suspend fun saveUser(user: User) {
        dataStore.updateData { preferences ->
            preferences.copy(user = mapper.mapFromDomain(user))
        }
    }

    override suspend fun clear() {
        dataStore.updateData { PreferencesDto() }
    }

}
