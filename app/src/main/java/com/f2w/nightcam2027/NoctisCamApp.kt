package com.f2w.nightcam2027

import android.app.Application
import com.f2w.nightcam2027.data.CameraPreferences
import com.f2w.nightcam2027.data.MediaGalleryRepository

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
