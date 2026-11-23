package com.mage241.isaacandroid

import android.app.Activity
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.opengl.GLSurfaceView
import android.widget.FrameLayout
import android.widget.TextView
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Native engine foundation test scene: C++ rendering/update, Android I/O. */
class NativeGameActivity : Activity() {
    private lateinit var surface: GLSurfaceView
    private var audioTrack: AudioTrack? = null
    private var dragPointer = -1
    private var dragOriginX = 0f
    private var dragOriginY = 0f
    @Volatile private var viewportWidth = 1f

    private external fun nativeSurfaceCreated()
    private external fun nativeResize(width: Int, height: Int)
    private external fun nativeSetInput(x: Float, y: Float, shoot: Boolean)
    private external fun nativeSetPlayer(x: Float, y: Float)
    private external fun nativeGetPlayerX(): Float
    private external fun nativeGetPlayerY(): Float
    private external fun nativeRender(deltaSeconds: Float)

    companion object { init { System.loadLibrary("isaac_engine") } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            )
        val saved = readSave()
        nativeSetPlayer(saved.optDouble("x", 0.0).toFloat(), saved.optDouble("y", 0.0).toFloat())

        surface = GLSurfaceView(this).apply {
            setEGLContextClientVersion(2)
            setRenderer(object : GLSurfaceView.Renderer {
                private var previousFrameNanos = 0L
                override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
                    nativeSurfaceCreated()
                    previousFrameNanos = System.nanoTime()
                }
                override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
                    viewportWidth = width.toFloat()
                    nativeResize(width, height)
                }
                override fun onDrawFrame(gl: GL10?) {
                    val now = System.nanoTime()
                    val dt = if (previousFrameNanos == 0L) 0f
                        else ((now - previousFrameNanos) / 1_000_000_000.0).toFloat()
                    previousFrameNanos = now
                    nativeRender(dt)
                }
            })
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        }

        val hint = TextView(this).apply {
            text = "NATIVE ENGINE TEST  •  LEFT: MOVE  •  RIGHT: SHOOT"
            setTextColor(0xFFEAE6EE.toInt())
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(16, 12, 16, 12)
            setBackgroundColor(0x990D1014.toInt())
        }
        setContentView(FrameLayout(this).apply {
            addView(surface, FrameLayout.LayoutParams(-1, -1))
            addView(hint, FrameLayout.LayoutParams(-1, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        })
        surface.setOnTouchListener { _, event -> handleTouch(event) }
    }

    private fun handleTouch(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val index = event.actionIndex
                val x = event.getX(index)
                val y = event.getY(index)
                if (x < viewportWidth * 0.5f && dragPointer == -1) {
                    dragPointer = event.getPointerId(index)
                    dragOriginX = x
                    dragOriginY = y
                    updateMovement(x, y)
                } else if (x >= viewportWidth * 0.5f) {
                    surface.queueEvent { nativeSetInput(0f, 0f, true) }
                    playShotSound()
                }
            }
            MotionEvent.ACTION_MOVE -> if (dragPointer != -1) {
                val index = event.findPointerIndex(dragPointer)
                if (index >= 0) updateMovement(event.getX(index), event.getY(index))
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
                if (event.actionMasked == MotionEvent.ACTION_CANCEL ||
                    event.getPointerId(event.actionIndex) == dragPointer) {
                    dragPointer = -1
                    surface.queueEvent { nativeSetInput(0f, 0f, false) }
                    saveProgress()
                }
            }
        }
        return true
    }

    private fun updateMovement(x: Float, y: Float) {
        val dx = (x - dragOriginX) / 85f
        val dy = (y - dragOriginY) / 85f
        val magnitude = sqrt(dx * dx + dy * dy)
        val scale = if (magnitude > 1f) 1f / magnitude else 1f
        surface.queueEvent {
            nativeSetInput(min(1f, max(-1f, dx * scale)),
                min(1f, max(-1f, dy * scale)), false)
        }
    }

    private fun playShotSound() {
        val sampleRate = 22_050
        val count = sampleRate / 12
        val pcm = ByteBuffer.allocateDirect(count * 2).order(ByteOrder.nativeOrder())
        for (i in 0 until count) {
            val envelope = 1.0 - i.toDouble() / count
            val sample = (kotlin.math.sin(2.0 * Math.PI * 660.0 * i / sampleRate) *
                envelope * 5000.0).toInt().toShort()
            pcm.putShort(sample)
        }
        pcm.flip()
        runCatching {
            audioTrack?.release()
            audioTrack = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(count * 2)
                .setTransferMode(AudioTrack.MODE_STATIC).build().also { track ->
                    track.write(pcm, count * 2, AudioTrack.WRITE_BLOCKING)
                    track.play()
                }
        }
    }

    private fun saveProgress() {
        surface.queueEvent {
            val x = nativeGetPlayerX()
            val y = nativeGetPlayerY()
            runOnUiThread {
                runCatching {
                    val target = File(filesDir, "native-engine-save.json")
                    val temp = File(filesDir, "native-engine-save.tmp")
                    temp.writeText(JSONObject().put("version", 1)
                        .put("x", x.toDouble()).put("y", y.toDouble()).toString())
                    if (!temp.renameTo(target)) {
                        target.writeText(temp.readText())
                        temp.delete()
                    }
                }
            }
        }
    }

    private fun readSave(): JSONObject = runCatching {
        val file = File(filesDir, "native-engine-save.json")
        if (file.isFile) JSONObject(file.readText()) else JSONObject()
    }.getOrDefault(JSONObject())

    override fun onPause() {
        saveProgress()
        surface.onPause()
        super.onPause()
    }
    override fun onResume() { super.onResume(); surface.onResume() }
    override fun onDestroy() {
        audioTrack?.let { track -> runCatching { track.stop() }; track.release() }
        audioTrack = null
        super.onDestroy()
    }
}
