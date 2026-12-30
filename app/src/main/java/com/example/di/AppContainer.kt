package com.example.di

import android.content.Context
import androidx.room.Room
import com.example.converter.ConverterManager
import com.example.data.AppDatabase
import com.example.data.ReaderPreferences
import com.example.data.RecentPdfRepository

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    private val database: AppDatabase = Room.databaseBuilder(
        appContext,
        AppDatabase::class.java,
        "pdf_reader_pr369.db"
    ).build()

    val readerPreferences = ReaderPreferences(appContext)
    val recentPdfRepository = RecentPdfRepository(
        context = appContext,
        dao = database.recentPdfDao(),
        preferences = readerPreferences
    )
    val converterManager = ConverterManager(appContext)
}
