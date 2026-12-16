package com.sara.wallpapers3d

import android.app.Activity
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File

class MainActivity : Activity() {
    companion object { const val IMAGE_NAME = "wallpaper_image" }

    private val pickImage = 4102
    private val imageFile by lazy { File(filesDir, IMAGE_NAME) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 48, 28, 28)
            setBackgroundColor(0xFF10131B.toInt())
        }
        val title = TextView(this).apply {
            text = "Sara Wallpapers 3D"
            textSize = 26f
            setTextColor(0xFFFFFFFF.toInt())
        }
        val intro = TextView(this).apply {
            text = "Crea un fondo Parallax que reacciona suavemente al movimiento del teléfono. Usa el diseño predeterminado o elige una imagen de tu galería."
            textSize = 16f
            setTextColor(0xFFD7DCE8.toInt())
            setPadding(0, 18, 0, 28)
        }
        val choose = Button(this).apply {
            text = "Elegir imagen de la galería"
            setOnClickListener {
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "image/*"
                }
                startActivityForResult(intent, pickImage)
            }
        }
        val apply = Button(this).apply {
            text = "Configurar fondo animado"
            setOnClickListener {
                val intent = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).apply {
                    putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                        ComponentName(this@MainActivity, SaraWallpaperService::class.java))
                }
                try {
                    startActivity(intent)
                } catch (e: Exception) {
                    Toast.makeText(this@MainActivity, "Elige el fondo desde los ajustes de fondos animados.", Toast.LENGTH_LONG).show()
                }
            }
        }
        val reset = Button(this).apply {
            text = "Usar imagen predeterminada"
            setOnClickListener {
                imageFile.delete()
                Toast.makeText(this@MainActivity, "Imagen predeterminada restaurada.", Toast.LENGTH_SHORT).show()
            }
        }
        val preview = ImageView(this).apply {
            setImageResource(R.drawable.wallpaper_thumb)
            adjustViewBounds = true
            maxHeight = (resources.displayMetrics.heightPixels * 0.35f).toInt()
            contentDescription = "Vista previa del fondo predeterminado"
        }
        val note = TextView(this).apply {
            text = "El diseño predeterminado tiene capas con profundidad. Una imagen de tu galería se mueve como una sola capa."
            textSize = 13f
            setTextColor(0xFFADB7C9.toInt())
            setPadding(0, 26, 0, 0)
        }
        root.addView(title); root.addView(intro); root.addView(preview); root.addView(apply); root.addView(choose); root.addView(reset); root.addView(note)
        setContentView(ScrollView(this).apply { setBackgroundColor(0xFF10131B.toInt()); addView(root) })
    }

    @Deprecated("Deprecated by Android; retained for broad device compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == pickImage && resultCode == RESULT_OK) {
            val uri: Uri = data?.data ?: return
            try {
                contentResolver.openInputStream(uri)?.use { input ->
                    val temp = File(filesDir, "$IMAGE_NAME.tmp")
                    temp.outputStream().use { output -> input.copyTo(output) }
                    check(temp.renameTo(imageFile)) { "No se pudo guardar" }
                }
                Toast.makeText(this, "Imagen guardada. Ya puedes configurar el fondo.", Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                Toast.makeText(this, "No se pudo importar la imagen: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
            }
        }
    }
}
