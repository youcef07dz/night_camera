package com.aistudio.nightcam

import android.app.Application
import com.aistudio.nightcam.data.CameraPreferences
import com.aistudio.nightcam.data.MediaGalleryRepository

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
