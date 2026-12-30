package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.readerDataStore by preferencesDataStore(name = "pdf_reader_prefs")

class ReaderPreferences(private val context: Context) {
    private object Keys {
        val NIGHT_INVERT = booleanPreferencesKey("night_invert_pdf")
        val SAMPLE_SEEDED = booleanPreferencesKey("sample_guide_seeded")
    }

    val nightInvertFlow: Flow<Boolean> = context.readerDataStore.data
        .map { prefs -> prefs[Keys.NIGHT_INVERT] ?: false }

    val sampleSeededFlow: Flow<Boolean> = context.readerDataStore.data
        .map { prefs -> prefs[Keys.SAMPLE_SEEDED] ?: false }

    suspend fun setNightInvert(enabled: Boolean) {
        context.readerDataStore.edit { prefs ->
            prefs[Keys.NIGHT_INVERT] = enabled
        }
    }

    suspend fun markSampleSeeded() {
        context.readerDataStore.edit { prefs ->
            prefs[Keys.SAMPLE_SEEDED] = true
        }
    }
}
