package com.f2w.nightcam2027.camera

import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.atomic.AtomicInteger
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.max

/**
 * Lightweight OpenGL ES 2.0 real-time viewfinder renderer optimized for ARMv7 GPUs.
 * Applies zero-lag exposure gain, shadow gamma lift, soft highlight roll-off,
 * micro-contrast, and night-vision color modes directly on the Camera2 preview stream.
 *
 * Thread-safe SurfaceTexture frame queue so session flushes on shutter speed changes
 * never drop the first new frame or stall the BufferQueue.
 */
class NightGlSurfaceView(context: Context) : GLSurfaceView(context) {

    private val renderer = NightPreviewRenderer(
        onSurfaceReady = { surface ->
            post { surfaceReadyListener?.invoke(surface) }
        },
        onSurfaceDestroyed = {
            post { surfaceDestroyedListener?.invoke() }
        },
        onFrameRendered = { fps ->
            post { fpsListener?.invoke(fps) }
        }
    )

    var surfaceReadyListener: ((Surface) -> Unit)? = null
    var surfaceDestroyedListener: (() -> Unit)? = null
    var fpsListener: ((Float) -> Unit)? = null

    init {
        setEGLContextClientVersion(2)
        preserveEGLContextOnPause = true
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    fun updateEnhancement(lightEnhance: Float, nightFilter: NightFilter) {
        renderer.lightLevel = lightEnhance.coerceIn(0f, 1f)
        renderer.nightMode = nightFilter.shaderMode
    }

    fun updateCameraGeometry(
        bufferWidth: Int,
        bufferHeight: Int,
        sensorOrientation: Int,
        isFrontCamera: Boolean
    ) {
        renderer.setCameraGeometry(bufferWidth, bufferHeight, sensorOrientation, isFrontCamera)
    }

    fun getPreviewSurface(): Surface? = renderer.outputSurface

    fun getBufferSize(): Pair<Int, Int> = renderer.bufferW to renderer.bufferH

    fun resetFpsCounter() {
        renderer.resetFpsCounter()
    }

    override fun onDetachedFromWindow() {
        queueEvent { renderer.release() }
        super.onDetachedFromWindow()
    }

    private class NightPreviewRenderer(
        private val onSurfaceReady: (Surface) -> Unit,
        private val onSurfaceDestroyed: () -> Unit,
        private val onFrameRendered: (Float) -> Unit
    ) : Renderer, SurfaceTexture.OnFrameAvailableListener {

        @Volatile var lightLevel: Float = 0.35f
        @Volatile var nightMode: Int = 0
        @Volatile var bufferW: Int = 1280
        @Volatile var bufferH: Int = 720
        @Volatile private var sensorOrientation: Int = 90
        @Volatile private var isFrontCamera: Boolean = false

        private val surfaceLock = Any()
        private val pendingFrames = AtomicInteger(0)

        private var viewWidth: Int = 1
        private var viewHeight: Int = 1

        private var program: Int = 0
        private var textureId: Int = 0
        private var surfaceTexture: SurfaceTexture? = null
        @Volatile var outputSurface: Surface? = null
            private set

        private val stMatrix = FloatArray(16)
        private val cropMatrix = FloatArray(16)
        @Volatile private var lastFpsEmitMs = 0L
        private val frameCounter = AtomicInteger(0)

        // Uniform & attribute locations
        private var aPositionLoc = 0
        private var aTexCoordLoc = 0
        private var uStMatrixLoc = 0
        private var uCropMatrixLoc = 0
        private var uGainLoc = 0
        private var uGammaLoc = 0
        private var uLiftLoc = 0
        private var uNightModeLoc = 0
        private var uTextureLoc = 0

        private val quadVertices: FloatBuffer = ByteBuffer
            .allocateDirect(QUAD_COORDS.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(QUAD_COORDS)
                position(0)
            }

        private val texCoords: FloatBuffer = ByteBuffer
            .allocateDirect(TEX_COORDS.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(TEX_COORDS)
                position(0)
            }

        init {
            Matrix.setIdentityM(stMatrix, 0)
            Matrix.setIdentityM(cropMatrix, 0)
        }

        fun setCameraGeometry(width: Int, height: Int, orientation: Int, front: Boolean) {
            bufferW = width.coerceAtLeast(160)
            bufferH = height.coerceAtLeast(120)
            sensorOrientation = orientation
            isFrontCamera = front
            synchronized(surfaceLock) {
                try {
                    surfaceTexture?.setDefaultBufferSize(bufferW, bufferH)
                } catch (_: RuntimeException) {
                }
            }
            recalculateCropMatrix()
        }

        fun resetFpsCounter() {
            frameCounter.set(0)
            lastFpsEmitMs = 0L
        }

        private fun recalculateCropMatrix() {
            Matrix.setIdentityM(cropMatrix, 0)
            val vw = viewWidth.coerceAtLeast(1).toFloat()
            val vh = viewHeight.coerceAtLeast(1).toFloat()
            val viewAspect = vw / vh

            val isPortraitBuffer = sensorOrientation == 90 || sensorOrientation == 270
            val effW = (if (isPortraitBuffer) bufferH else bufferW).toFloat()
            val effH = (if (isPortraitBuffer) bufferW else bufferH).toFloat()
            val bufAspect = effW / max(1f, effH)

            var scaleX = 1f
            var scaleY = 1f
            if (bufAspect > viewAspect) {
                scaleX = bufAspect / viewAspect
            } else {
                scaleY = viewAspect / bufAspect
            }

            if (isFrontCamera) {
                // Mirroring handled gracefully by Camera2 SurfaceTexture transform on most HALs
            }
            Matrix.scaleM(cropMatrix, 0, scaleX, scaleY, 1f)
        }

        override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
            GLES20.glClearColor(0.016f, 0.024f, 0.035f, 1.0f)
            program = buildProgram(VERTEX_SHADER, FRAGMENT_SHADER)
            aPositionLoc = GLES20.glGetAttribLocation(program, "aPosition")
            aTexCoordLoc = GLES20.glGetAttribLocation(program, "aTexCoord")
            uStMatrixLoc = GLES20.glGetUniformLocation(program, "uStMatrix")
            uCropMatrixLoc = GLES20.glGetUniformLocation(program, "uCropMatrix")
            uGainLoc = GLES20.glGetUniformLocation(program, "uGain")
            uGammaLoc = GLES20.glGetUniformLocation(program, "uGamma")
            uLiftLoc = GLES20.glGetUniformLocation(program, "uLift")
            uNightModeLoc = GLES20.glGetUniformLocation(program, "uNightMode")
            uTextureLoc = GLES20.glGetUniformLocation(program, "sTexture")

            val textures = IntArray(1)
            GLES20.glGenTextures(1, textures, 0)
            textureId = textures[0]
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId)
            GLES20.glTexParameteri(
                GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
                GLES20.GL_TEXTURE_MIN_FILTER,
                GLES20.GL_LINEAR
            )
            GLES20.glTexParameteri(
                GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
                GLES20.GL_TEXTURE_MAG_FILTER,
                GLES20.GL_LINEAR
            )
            GLES20.glTexParameteri(
                GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
                GLES20.GL_TEXTURE_WRAP_S,
                GLES20.GL_CLAMP_TO_EDGE
            )
            GLES20.glTexParameteri(
                GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
                GLES20.GL_TEXTURE_WRAP_T,
                GLES20.GL_CLAMP_TO_EDGE
            )

            val createdSurface: Surface
            synchronized(surfaceLock) {
                releaseSurfaceOnlyLocked()
                pendingFrames.set(0)
                val st = SurfaceTexture(textureId).apply {
                    setDefaultBufferSize(bufferW, bufferH)
                    setOnFrameAvailableListener(this@NightPreviewRenderer)
                }
                surfaceTexture = st
                createdSurface = Surface(st)
                outputSurface = createdSurface
            }
            onSurfaceReady(createdSurface)
        }

        override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
            viewWidth = width.coerceAtLeast(1)
            viewHeight = height.coerceAtLeast(1)
            GLES20.glViewport(0, 0, viewWidth, viewHeight)
            recalculateCropMatrix()
        }

        override fun onFrameAvailable(surfaceTexture: SurfaceTexture?) {
            pendingFrames.incrementAndGet()
            val count = frameCounter.incrementAndGet()
            val now = System.currentTimeMillis()
            val prev = lastFpsEmitMs
            if (prev == 0L) {
                lastFpsEmitMs = now
            } else {
                val delta = now - prev
                if (delta >= 1000L) {
                    val fps = (count * 1000f) / delta.toFloat()
                    frameCounter.set(0)
                    lastFpsEmitMs = now
                    onFrameRendered(fps)
                }
            }
        }

        override fun onDrawFrame(gl: GL10?) {
            // Drain all pending frames so the Camera2 BufferQueue never stalls on shutter reset
            synchronized(surfaceLock) {
                val st = surfaceTexture ?: return
                var count = pendingFrames.getAndSet(0)
                if (count > 0) {
                    // Cap loop just in case of bursty HAL output
                    val drain = count.coerceAtMost(8)
                    for (i in 0 until drain) {
                        try {
                            st.updateTexImage()
                        } catch (_: RuntimeException) {
                            break
                        }
                    }
                    try {
                        st.getTransformMatrix(stMatrix)
                    } catch (_: RuntimeException) {
                    }
                }
            }

            if (program == 0) return

            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            GLES20.glUseProgram(program)

            val level = lightLevel
            val gain = ShutterFormatters.lightLevelToGain(level)
            val gamma = ShutterFormatters.lightLevelToGamma(level)
            val lift = level * 0.045f

            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId)
            GLES20.glUniform1i(uTextureLoc, 0)
            GLES20.glUniformMatrix4fv(uStMatrixLoc, 1, false, stMatrix, 0)
            GLES20.glUniformMatrix4fv(uCropMatrixLoc, 1, false, cropMatrix, 0)
            GLES20.glUniform1f(uGainLoc, gain)
            GLES20.glUniform1f(uGammaLoc, 1.0f / gamma)
            GLES20.glUniform1f(uLiftLoc, lift)
            GLES20.glUniform1i(uNightModeLoc, nightMode)

            quadVertices.position(0)
            GLES20.glEnableVertexAttribArray(aPositionLoc)
            GLES20.glVertexAttribPointer(aPositionLoc, 2, GLES20.GL_FLOAT, false, 0, quadVertices)

            texCoords.position(0)
            GLES20.glEnableVertexAttribArray(aTexCoordLoc)
            GLES20.glVertexAttribPointer(aTexCoordLoc, 2, GLES20.GL_FLOAT, false, 0, texCoords)

            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

            GLES20.glDisableVertexAttribArray(aPositionLoc)
            GLES20.glDisableVertexAttribArray(aTexCoordLoc)
        }

        private fun releaseSurfaceOnlyLocked() {
            val oldSurface = outputSurface
            val oldSt = surfaceTexture
            outputSurface = null
            surfaceTexture = null
            pendingFrames.set(0)
            if (oldSurface != null) {
                onSurfaceDestroyed()
                oldSurface.release()
            }
            oldSt?.setOnFrameAvailableListener(null)
            oldSt?.release()
        }

        fun release() {
            synchronized(surfaceLock) {
                releaseSurfaceOnlyLocked()
            }
            if (program != 0) {
                if (EGL14.eglGetCurrentContext() != EGL14.EGL_NO_CONTEXT) {
                    GLES20.glDeleteProgram(program)
                }
                program = 0
            }
        }

        private fun buildProgram(vertexSrc: String, fragmentSrc: String): Int {
            val vs = compileShader(GLES20.GL_VERTEX_SHADER, vertexSrc)
            val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSrc)
            val prog = GLES20.glCreateProgram()
            GLES20.glAttachShader(prog, vs)
            GLES20.glAttachShader(prog, fs)
            GLES20.glLinkProgram(prog)
            GLES20.glDeleteShader(vs)
            GLES20.glDeleteShader(fs)
            return prog
        }

        private fun compileShader(type: Int, src: String): Int {
            val shader = GLES20.glCreateShader(type)
            GLES20.glShaderSource(shader, src)
            GLES20.glCompileShader(shader)
            return shader
        }

        companion object {
            private val QUAD_COORDS = floatArrayOf(
                -1f, -1f,
                1f, -1f,
                -1f, 1f,
                1f, 1f
            )

            private val TEX_COORDS = floatArrayOf(
                0f, 0f,
                1f, 0f,
                0f, 1f,
                1f, 1f
            )

            private const val VERTEX_SHADER = """
                attribute vec4 aPosition;
                attribute vec4 aTexCoord;
                uniform mat4 uStMatrix;
                uniform mat4 uCropMatrix;
                varying vec2 vTexCoord;
                void main() {
                    gl_Position = uCropMatrix * aPosition;
                    vTexCoord = (uStMatrix * aTexCoord).xy;
                }
            """

            private const val FRAGMENT_SHADER = """
                #extension GL_OES_EGL_image_external : require
                precision mediump float;
                varying vec2 vTexCoord;
                uniform samplerExternalOES sTexture;
                uniform float uGain;
                uniform float uGamma;
                uniform float uLift;
                uniform int uNightMode;

                void main() {
                    vec3 color = texture2D(sTexture, vTexCoord).rgb;

                    color = max(color, vec3(0.0));
                    if (uGain > 1.001) {
                        color = color * uGain;
                        color = color / (vec3(1.0) + color * 0.28);
                        color = pow(clamp(color + vec3(uLift), 0.0, 1.0), vec3(uGamma));
                        color = clamp((color - 0.5) * 1.08 + 0.5, 0.0, 1.0);
                    }

                    float luma = dot(color, vec3(0.299, 0.587, 0.114));
                    if (uNightMode == 1) {
                        float boosted = clamp(pow(luma, 0.90) * 1.12, 0.0, 1.0);
                        color = vec3(boosted * 0.14, boosted * 1.0, boosted * 0.30);
                    } else if (uNightMode == 2) {
                        float boosted = clamp(pow(luma, 0.92) * 1.08, 0.0, 1.0);
                        color = vec3(boosted * 1.0, boosted * 0.66, boosted * 0.12);
                    } else if (uNightMode == 3) {
                        float boosted = clamp((luma - 0.45) * 1.18 + 0.45, 0.0, 1.0);
                        color = vec3(boosted);
                    }

                    gl_FragColor = vec4(color, 1.0);
                }
            """
        }
    }
}
