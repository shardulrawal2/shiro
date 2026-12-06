package com.coderGtm.yantra.ui.wallpaper

import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.coderGtm.yantra.YantraApplication
import com.coderGtm.yantra.databinding.ActivityWallpaperCropBinding
import com.coderGtm.yantra.network.HttpClientProvider
import com.coderGtm.yantra.prefs.YantraPrefs
import com.coderGtm.yantra.theme.ThemeRegistry
import com.yalantis.ucrop.UCrop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

/**
 * SCR-08: Wallpaper Picker, Aspect-Ratio uCrop Cropper, and FLAG_SYSTEM Wallpaper Applier.
 */
class WallpaperCropActivity : AppCompatActivity() {

    private lateinit var binding: ActivityWallpaperCropBinding
    private lateinit var prefs: YantraPrefs

    private val pickImageLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri == null) {
                binding.wallpaperStatusText.text = "Image selection canceled."
                return@registerForActivityResult
            }
            prepareAndStartCrop(uri)
        }

    private val uCropLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val data = result.data
            if (result.resultCode == RESULT_OK && data != null) {
                val croppedUri = UCrop.getOutput(data)
                if (croppedUri == null) {
                    cleanupTempWallpaperFiles(cacheDir)
                    return@registerForActivityResult
                }
                applyCroppedWallpaper(croppedUri)
            } else if (result.resultCode == UCrop.RESULT_ERROR && data != null) {
                cleanupTempWallpaperFiles(cacheDir)
                val err = UCrop.getError(data)
                binding.wallpaperStatusText.text = "Crop failed: ${err?.message ?: "unknown error"}"
            } else {
                cleanupTempWallpaperFiles(cacheDir)
                binding.wallpaperStatusText.text = "Crop canceled."
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityWallpaperCropBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applySystemBarInsets()
        prefs = (application as YantraApplication).prefs

        binding.pickImageBtn.setOnClickListener { pickImageLauncher.launch("image/*") }
        binding.randomWallpaperBtn.setOnClickListener { fetchAndApplyRandomWallpaper() }
        binding.useSystemWallpaperBtn.setOnClickListener {
            prefs.useSystemWallpaper = true
            prefs.defaultWallpaper = false
            binding.wallpaperStatusText.text = "Using existing OS system wallpaper."
            finish()
        }
        binding.resetSolidBgBtn.setOnClickListener {
            prefs.useSystemWallpaper = false
            prefs.defaultWallpaper = true
            binding.wallpaperStatusText.text = "Reset to solid Shiro theme background."
            finish()
        }
        binding.closeWallpaperBtn.setOnClickListener { finish() }

        when (intent.getStringExtra(EXTRA_MODE)?.lowercase()) {
            "pick" -> pickImageLauncher.launch("image/*")
            "random" -> fetchAndApplyRandomWallpaper()
            "system" -> {
                prefs.useSystemWallpaper = true
                prefs.defaultWallpaper = false
                finish()
            }
            "reset" -> {
                prefs.useSystemWallpaper = false
                prefs.defaultWallpaper = true
                finish()
            }
        }
    }

    private fun prepareAndStartCrop(sourceUri: Uri) {
        binding.wallpaperStatusText.text = "Preparing image..."
        lifecycleScope.launch {
            val prepared = withContext(Dispatchers.IO) {
                runCatching {
                    val (w, h) = targetMetrics()
                    val decoded = decodeDownscaledBitmap(this@WallpaperCropActivity, sourceUri, w, h)
                        ?: error("Unable to decode selected image.")
                    val srcCache = File(cacheDir, TEMP_SRC_FILE)
                    writeCompressedJpeg(decoded, srcCache, maxBytes = MAX_WALLPAPER_BYTES)
                    decoded.recycle()
                    srcCache
                }
            }

            prepared.onSuccess { srcFile ->
                val destFile = File(cacheDir, TEMP_CROPPED_FILE)
                if (destFile.exists()) destFile.delete()
                val (w, h) = targetMetrics()
                val options = buildDarkUCropOptions(prefs)
                val cropIntent = UCrop.of(Uri.fromFile(srcFile), Uri.fromFile(destFile))
                    .withAspectRatio(w.toFloat(), h.toFloat())
                    .withMaxResultSize(w, h)
                    .withOptions(options)
                    .getIntent(this@WallpaperCropActivity)
                uCropLauncher.launch(cropIntent)
            }.onFailure { err ->
                cleanupTempWallpaperFiles(cacheDir)
                binding.wallpaperStatusText.text = err.message ?: "Failed to load image."
            }
        }
    }

    private fun applyCroppedWallpaper(croppedUri: Uri) {
        binding.wallpaperStatusText.text = "Applying home screen wallpaper..."
        lifecycleScope.launch {
            val res = withContext(Dispatchers.IO) {
                try {
                    runCatching {
                        val (w, h) = targetMetrics()
                        val bitmap = decodeDownscaledBitmap(this@WallpaperCropActivity, croppedUri, w, h)
                            ?: error("Unable to read cropped wallpaper.")
                        val finalFile = File(cacheDir, TEMP_FINAL_FILE)
                        writeCompressedJpeg(bitmap, finalFile, MAX_WALLPAPER_BYTES)
                        val finalBitmap = BitmapFactory.decodeFile(finalFile.absolutePath) ?: bitmap
                        WallpaperManager.getInstance(applicationContext).setBitmap(
                            finalBitmap,
                            null,
                            true,
                            WallpaperManager.FLAG_SYSTEM,
                        )
                        if (finalBitmap !== bitmap) bitmap.recycle()
                        finalBitmap.recycle()
                    }
                } finally {
                    cleanupTempWallpaperFiles(cacheDir)
                    if (croppedUri.scheme == "file") {
                        croppedUri.path?.let { path ->
                            val file = File(path)
                            if (file.parentFile?.absolutePath == cacheDir.absolutePath && file.exists()) {
                                file.delete()
                            }
                        }
                    }
                }
            }

            res.onSuccess {
                prefs.useSystemWallpaper = true
                prefs.defaultWallpaper = false
                binding.wallpaperStatusText.text = "Wallpaper updated."
                finish()
            }.onFailure { err ->
                binding.wallpaperStatusText.text = "Wallpaper error: ${err.message}"
            }
        }
    }

    private fun fetchAndApplyRandomWallpaper() {
        binding.wallpaperStatusText.text = "Fetching random wallpaper..."
        lifecycleScope.launch {
            val res = withContext(Dispatchers.IO) {
                try {
                    runCatching {
                        val (w, h) = targetMetrics()
                        val url = "https://picsum.photos/$w/$h"
                        val request = Request.Builder().url(url).get().build()
                        HttpClientProvider.executeGetWithBackoff(HttpClientProvider.utilityClient, request).use { resp ->
                            if (!resp.isSuccessful) error("Wallpaper download failed (HTTP ${resp.code})")
                            val rawBytes = resp.body?.bytes() ?: error("Empty wallpaper response")
                            val rawFile = File(cacheDir, TEMP_RANDOM_RAW_FILE).apply {
                                writeBytes(rawBytes)
                            }
                            val decoded = decodeDownscaledBitmap(this@WallpaperCropActivity, Uri.fromFile(rawFile), w, h)
                                ?: error("Invalid wallpaper image received.")
                            val finalFile = File(cacheDir, TEMP_RANDOM_FINAL_FILE)
                            writeCompressedJpeg(decoded, finalFile, MAX_WALLPAPER_BYTES)
                            val compressedBitmap = BitmapFactory.decodeFile(finalFile.absolutePath) ?: decoded
                            WallpaperManager.getInstance(applicationContext).setBitmap(
                                compressedBitmap,
                                null,
                                true,
                                WallpaperManager.FLAG_SYSTEM,
                            )
                            if (compressedBitmap !== decoded) decoded.recycle()
                            compressedBitmap.recycle()
                        }
                    }
                } finally {
                    cleanupTempWallpaperFiles(cacheDir)
                }
            }

            res.onSuccess {
                prefs.useSystemWallpaper = true
                prefs.defaultWallpaper = false
                binding.wallpaperStatusText.text = "Random wallpaper applied."
                finish()
            }.onFailure { err ->
                binding.wallpaperStatusText.text = "Offline or network error: ${err.message}"
            }
        }
    }

    private fun applySystemBarInsets() {
        val baseLeft = binding.root.paddingLeft
        val baseTop = binding.root.paddingTop
        val baseRight = binding.root.paddingRight
        val baseBottom = binding.root.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(
                baseLeft + bars.left,
                baseTop + bars.top,
                baseRight + bars.right,
                baseBottom + bars.bottom,
            )
            insets
        }
        ViewCompat.requestApplyInsets(binding.root)
    }

    override fun onDestroy() {
        if (isFinishing) {
            cleanupTempWallpaperFiles(cacheDir)
        }
        super.onDestroy()
    }

    private fun targetMetrics(): Pair<Int, Int> {
        val dm = resources.displayMetrics
        return dm.widthPixels.coerceAtLeast(720) to dm.heightPixels.coerceAtLeast(1280)
    }

    companion object {
        const val EXTRA_MODE = "bg_mode"
        const val MAX_WALLPAPER_BYTES = 1_500_000
        private const val TEMP_SRC_FILE = "shiro_wp_src.jpg"
        private const val TEMP_CROPPED_FILE = "shiro_wp_cropped.jpg"
        private const val TEMP_FINAL_FILE = "shiro_wp_final.jpg"
        private const val TEMP_RANDOM_RAW_FILE = "shiro_wp_random_raw.jpg"
        private const val TEMP_RANDOM_FINAL_FILE = "shiro_wp_random.jpg"

        private val TEMP_WALLPAPER_FILES = listOf(
            TEMP_SRC_FILE,
            TEMP_CROPPED_FILE,
            TEMP_FINAL_FILE,
            TEMP_RANDOM_RAW_FILE,
            TEMP_RANDOM_FINAL_FILE,
        )

        internal fun cleanupTempWallpaperFiles(cacheDir: File) {
            TEMP_WALLPAPER_FILES.forEach { name ->
                val file = File(cacheDir, name)
                if (file.exists()) {
                    file.delete()
                }
            }
        }

        internal fun buildDarkUCropOptions(prefs: YantraPrefs): UCrop.Options {
            val active = ThemeRegistry.resolveActivePalette(prefs)
            val accent = if (active.palette.isDark) active.success else 0xFF00E676.toInt()
            return UCrop.Options().apply {
                setCompressionFormat(Bitmap.CompressFormat.JPEG)
                setCompressionQuality(92)
                setToolbarColor(0xFF121212.toInt())
                setStatusBarColor(0xFF000000.toInt())
                setRootViewBackgroundColor(0xFF121212.toInt())
                setToolbarWidgetColor(0xFFFFFFFF.toInt())
                setActiveControlsWidgetColor(accent)
                setDimmedLayerColor(0xCC000000.toInt())
                setToolbarTitle("Crop Shiro Wallpaper")
            }
        }

        fun createIntent(context: Context, mode: String): Intent =
            Intent(context, WallpaperCropActivity::class.java).apply {
                putExtra(EXTRA_MODE, mode)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

        internal fun calculateInSampleSize(
            rawWidth: Int,
            rawHeight: Int,
            reqWidth: Int,
            reqHeight: Int,
        ): Int {
            var inSampleSize = 1
            if (rawHeight > reqHeight || rawWidth > reqWidth) {
                val halfHeight = rawHeight / 2
                val halfWidth = rawWidth / 2
                while ((halfHeight / inSampleSize) >= reqHeight && (halfWidth / inSampleSize) >= reqWidth) {
                    inSampleSize *= 2
                }
            }
            return inSampleSize.coerceAtLeast(1)
        }

        private fun decodeDownscaledBitmap(
            context: Context,
            uri: Uri,
            reqWidth: Int,
            reqHeight: Int,
        ): Bitmap? {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            }
            if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(
                    boundsOpts.outWidth,
                    boundsOpts.outHeight,
                    reqWidth,
                    reqHeight,
                )
            }
            return context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            }
        }

        private fun writeCompressedJpeg(bitmap: Bitmap, dest: File, maxBytes: Int) {
            var quality = 92
            val baos = ByteArrayOutputStream()
            while (quality >= 60) {
                baos.reset()
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality, baos)
                if (baos.size() <= maxBytes) break
                quality -= 8
            }
            FileOutputStream(dest).use { fos ->
                fos.write(baos.toByteArray())
                fos.flush()
            }
        }
    }
}
