package com.f2w.subframe

import android.app.Application
import com.f2w.subframe.data.CameraPreferences
import com.f2w.subframe.data.MediaGalleryRepository

class NoctisCamApp : Application() {
    lateinit var preferences: CameraPreferences
        private set

    lateinit var galleryRepository: MediaGalleryRepository
        private set

    override fun onCreate() {
        super.onCreate()
        preferences = CameraPreferences(this)
        galleryRepository = MediaGalleryRepository(this)
    }
}
