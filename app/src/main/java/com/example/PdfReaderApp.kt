package com.example

import android.app.Application
import com.example.di.AppContainer
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

class PdfReaderApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        // Initialize PDFBox-Android assets once so full-text search works cleanly across all API levels
        PDFBoxResourceLoader.init(applicationContext)
        container = AppContainer(this)
    }
}
