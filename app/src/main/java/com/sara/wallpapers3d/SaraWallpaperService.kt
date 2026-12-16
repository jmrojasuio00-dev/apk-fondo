package com.sara.wallpapers3d

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.ExifInterface
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import java.io.File
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Capa del fondo. Las medidas usan el lienzo de la maqueta: 390 x 844. */
private class Layer(
    val asset: String?,
    val rect: RectF,
    val distance: Float,   // desplazamiento máximo
    val lag: Float         // retardo en segundos
) {
    var bitmap: Bitmap? = null
    var ax = 0f
    var ay = 0f
    var x = 0f
    var y = 0f

    fun follow(tx: Float, ty: Float, dt: Float) {
        if (lag <= 0f) return
        // Dos filtros seguidos: arranca despacio y frena poco a poco.
        val a = 1f - exp(-dt / (lag / 2f))
        ax += (tx - ax) * a
        ay += (ty - ay) * a
        x += (ax - x) * a
        y += (ay - y) * a
    }
}

private class Particle {
    var x = Random.nextFloat() * 390f
    var y = Random.nextFloat() * 844f
    val z = Random.nextFloat()
    val phase = Random.nextFloat() * 6f
}

private fun box(left: Float, top: Float, width: Float, height: Float) =
    RectF(left, top, left + width, top + height)

class SaraWallpaperService : WallpaperService() {
    override fun onCreateEngine(): Engine = SaraEngine()

    inner class SaraEngine : Engine(), SensorEventListener {
        private val sensorManager = getSystemService(SENSOR_SERVICE) as SensorManager
        private val sensor = sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        private val handler = Handler(Looper.getMainLooper())
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
        private val dark = 0xFF0B0B0D.toInt()
        private val clear = 0x000B0B0D
        private val topShade = Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, 170f, intArrayOf(dark, dark, clear),
                floatArrayOf(0f, 0.25f, 1f), Shader.TileMode.CLAMP)
        }
        private val bottomShade = Paint().apply {
            shader = LinearGradient(0f, 734f, 0f, 844f, intArrayOf(clear, dark, dark),
                floatArrayOf(0f, 0.65f, 1f), Shader.TileMode.CLAMP)
        }

        // Mismo orden y posiciones que la maqueta (de atrás hacia delante).
        private val background = Layer("bg2.jpg", box(-137.8f, 12.9f, 665.6f, 888.2f), 2.5f, 1.1f)
        private val shadows = listOf(
            Layer("arr.webp", box(82f, 94f, 210f, 307f), 17.5f, 0.95f),
            Layer("der.webp", box(198f, 171f, 225f, 474f), 12.5f, 0.7f),
            Layer("izq.webp", box(-17f, 179f, 238f, 467f), 7.5f, 0.45f)
        )
        private val person = Layer("main.webp", box(-94f, 81f, 545f, 727f), 0f, 0f)

        private var custom: Bitmap? = null
        private var customStamp = -1L
        private val particles = List(90) { Particle() }

        private var visible = false
        private var last = 0L
        private var tiltX = 0f
        private var tiltY = 0f
        private var baseX = Float.NaN
        private var baseY = 0f

        private val drawTask: Runnable = Runnable { drawFrame() }

        override fun onVisibilityChanged(visibleNow: Boolean) {
            visible = visibleNow
            if (visibleNow) start() else stop()
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            if (visible) drawFrame()
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            visible = false
            stop()
            super.onSurfaceDestroyed(holder)
        }

        override fun onDestroy() {
            visible = false
            stop()
            release()
            super.onDestroy()
        }

        private fun start() {
            loadImages()
            stop()
            baseX = Float.NaN
            last = SystemClock.uptimeMillis()
            sensor?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
            handler.post(drawTask)
        }

        private fun stop() {
            sensorManager.unregisterListener(this)
            handler.removeCallbacks(drawTask)
        }

        private fun release() {
            (shadows + background + person).forEach { it.bitmap = null }
            custom = null
            customStamp = -1L
        }

        /** Vuelve a cargar si el usuario cambió o quitó su imagen. */
        private fun loadImages() {
            val file = File(filesDir, MainActivity.IMAGE_NAME)
            val stamp = if (file.exists()) file.lastModified() else 0L
            if (stamp != customStamp) {
                custom = if (stamp != 0L) decodeUserImage(file) else null
                customStamp = stamp
            }
            if (custom == null) {
                (shadows + background + person).forEach { layer ->
                    if (layer.bitmap == null) {
                        layer.bitmap = assets.open(layer.asset!!).use { BitmapFactory.decodeStream(it) }
                    }
                }
            }
        }

        /** Reduce las fotos grandes y respeta la orientación guardada por la cámara. */
        private fun decodeUserImage(file: File): Bitmap? = try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / sample > 2560) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeFile(file.absolutePath, options)?.let { bmp ->
                val m = Matrix()
                when (ExifInterface(file.absolutePath).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.setScale(-1f, 1f)
                    ExifInterface.ORIENTATION_ROTATE_180 -> m.setRotate(180f)
                    ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.setScale(1f, -1f)
                    ExifInterface.ORIENTATION_TRANSPOSE -> { m.setRotate(90f); m.postScale(-1f, 1f) }
                    ExifInterface.ORIENTATION_ROTATE_90 -> m.setRotate(90f)
                    ExifInterface.ORIENTATION_TRANSVERSE -> { m.setRotate(-90f); m.postScale(-1f, 1f) }
                    ExifInterface.ORIENTATION_ROTATE_270 -> m.setRotate(-90f)
                }
                if (m.isIdentity) bmp else Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            }
        } catch (e: Exception) {
            null
        } catch (e: OutOfMemoryError) {
            null
        }

        override fun onSensorChanged(event: SensorEvent) {
            val gx = event.values[0]
            val gy = event.values[1]
            if (baseX.isNaN()) { baseX = gx; baseY = gy }
            // La posición "neutra" se adapta despacio a como se sostiene el teléfono.
            baseX += (gx - baseX) * 0.004f
            baseY += (gy - baseY) * 0.004f
            tiltX = (-(gx - baseX) / 3.5f).coerceIn(-1f, 1f)
            tiltY = ((gy - baseY) / 3.5f).coerceIn(-1f, 1f)
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

        private fun drawFrame() {
            handler.removeCallbacks(drawTask)
            val now = SystemClock.uptimeMillis()
            val dt = min(0.05f, (now - last) / 1000f)
            last = now
            val holder = surfaceHolder
            var canvas: Canvas? = null
            try {
                canvas = if (Build.VERSION.SDK_INT >= 26) holder.lockHardwareCanvas() else holder.lockCanvas()
                if (canvas != null) render(canvas, now, dt)
            } catch (e: Exception) {
                // La superficie puede desaparecer mientras se dibuja.
            } finally {
                if (canvas != null) try { holder.unlockCanvasAndPost(canvas) } catch (e: Exception) {}
            }
            if (visible) handler.postDelayed(drawTask, 33L)
        }

        private fun render(canvas: Canvas, now: Long, dt: Float) {
            canvas.drawColor(dark)
            val scale = max(canvas.width / 390f, canvas.height / 844f)
            canvas.save()
            canvas.translate((canvas.width - 390f * scale) / 2f, (canvas.height - 844f * scale) / 2f)
            canvas.scale(scale, scale)

            val image = custom
            if (image != null) {
                background.follow(tiltX, tiltY, dt)
                val cover = max(390f / image.width, 844f / image.height) * 1.08f
                val w = image.width * cover
                val h = image.height * cover
                val rect = box((390f - w) / 2f - background.x * 12f, (844f - h) / 2f - background.y * 6f, w, h)
                canvas.drawBitmap(image, null, rect, paint)
            } else {
                draw(canvas, background, dt)
                canvas.drawRect(0f, 0f, 390f, 170f, topShade)
                shadows.forEach { draw(canvas, it, dt) }
                draw(canvas, person, dt)
                canvas.drawRect(0f, 734f, 390f, 844f, bottomShade)
            }
            drawParticles(canvas, now, dt)
            canvas.restore()
        }

        private fun draw(canvas: Canvas, layer: Layer, dt: Float) {
            val bmp = layer.bitmap ?: return
            layer.follow(tiltX, tiltY, dt)
            canvas.save()
            canvas.translate(-layer.x * layer.distance, -layer.y * layer.distance * 0.4f)
            canvas.drawBitmap(bmp, null, layer.rect, paint)
            canvas.restore()
        }

        private fun drawParticles(canvas: Canvas, now: Long, dt: Float) {
            val drift = shadows[1]
            val frames = dt * 60f
            particles.forEach { p ->
                p.y -= (0.1f + p.z * 0.35f) * frames
                p.x += sin(now / 1600f + p.phase) * 0.15f * frames
                if (p.y < -5f) { p.y = 850f; p.x = Random.nextFloat() * 390f }
                dot.color = ((((0.15f + p.z * 0.5f) * 255).toInt()) shl 24) or 0xE1E1E8
                canvas.drawCircle(p.x + drift.x * p.z * 14f, p.y + drift.y * p.z * 8f, 0.5f + p.z * 1.8f, dot)
            }
        }
    }
}
