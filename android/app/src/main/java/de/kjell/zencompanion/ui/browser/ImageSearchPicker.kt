package de.kjell.zencompanion.ui.browser

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/** Where the picture comes from. */
internal enum class ImageSearchSource { LIBRARY, CAMERA, CLIPBOARD }

internal sealed interface ImageSearchOutcome {
    class Picked(val jpeg: ByteArray) : ImageSearchOutcome
    data object Cancelled : ImageSearchOutcome
    data object Failed : ImageSearchOutcome

    /** The camera is turned off for the whole app. */
    data object CameraOff : ImageSearchOutcome
}

internal object ImageSearchPictures {
    /**
     * Enough for an engine to recognise what is shown, small enough to send
     * over a slow connection.
     */
    const val MAX_SIDE = 1200

    fun hasCamera(context: Context): Boolean =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)

    /** Asks only what kind of thing is there, so no paste note comes up. */
    fun clipboardHasImage(context: Context): Boolean {
        val description = context.getSystemService(ClipboardManager::class.java)?.primaryClipDescription ?: return false
        return hasImage(description)
    }

    private fun hasImage(description: ClipDescription): Boolean = description.hasMimeType("image/*")

    fun clipboardImage(context: Context): Uri? {
        val clip = context.getSystemService(ClipboardManager::class.java)?.primaryClip ?: return null
        return (0 until clip.itemCount).firstNotNullOfOrNull { clip.getItemAt(it).uri }
    }

    /** The size a picture is sent at: never larger than it is. */
    fun fitted(width: Int, height: Int): Pair<Int, Int> {
        val factor = minOf(1f, MAX_SIDE.toFloat() / max(width, height))
        return max(1, (width * factor).roundToInt()) to max(1, (height * factor).roundToInt())
    }

    /**
     * A fresh JPEG of the picture, upright and scaled down. Only pixels are
     * carried over: the place and the camera a photo names stay on the phone.
     */
    fun jpeg(context: Context, uri: Uri): ByteArray? = runCatching {
        val source = if (Build.VERSION.SDK_INT >= 28) decode(context, uri) else decodeOld(context, uri)
        source?.let(::jpeg)
    }.getOrNull()

    fun jpeg(bitmap: Bitmap): ByteArray? {
        val (width, height) = fitted(bitmap.width, bitmap.height)
        // JPEG has no transparency, and a cut-out reads best on white.
        val flat = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(flat).apply {
            drawColor(Color.WHITE)
            drawBitmap(Bitmap.createScaledBitmap(bitmap, width, height, true), 0f, 0f, null)
        }
        val out = ByteArrayOutputStream()
        return if (flat.compress(Bitmap.CompressFormat.JPEG, 85, out)) out.toByteArray() else null
    }

    @androidx.annotation.RequiresApi(28)
    private fun decode(context: Context, uri: Uri): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            val (width, height) = fitted(info.size.width, info.size.height)
            decoder.setTargetSize(width, height)
            // Drawn onto a canvas afterwards, which a hardware bitmap cannot be.
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }

    /** How a photo's stored pixels become upright: turned first, then mirrored left to right. */
    fun turn(orientation: Int?): Pair<Float, Boolean> = when (orientation) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> 0f to true
        ExifInterface.ORIENTATION_ROTATE_180 -> 180f to false
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> 180f to true
        ExifInterface.ORIENTATION_TRANSPOSE -> 90f to true
        ExifInterface.ORIENTATION_ROTATE_90 -> 90f to false
        ExifInterface.ORIENTATION_TRANSVERSE -> 270f to true
        ExifInterface.ORIENTATION_ROTATE_270 -> 270f to false
        else -> 0f to false
    }

    /** Before Android 9: the photo's own turn has to be applied by hand. */
    private fun decodeOld(context: Context, uri: Uri): Bitmap? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val options = BitmapFactory.Options().apply {
            inSampleSize = max(1, Integer.highestOneBit(max(1, max(bounds.outWidth, bounds.outHeight) / MAX_SIDE)))
        }
        val bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
        val orientation = resolver.openInputStream(uri)?.use {
            ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }
        val (degrees, mirrored) = turn(orientation)
        if (degrees == 0f && !mirrored) return bitmap
        val upright = Matrix().apply {
            postRotate(degrees)
            if (mirrored) postScale(-1f, 1f)
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, upright, true)
    }

    /** One photo at a time, gone again as soon as it is read. */
    fun cameraFile(context: Context): File =
        File(context.cacheDir, "image_search").apply { mkdirs() }.resolve("photo.jpg")

    /**
     * A photo left behind when the app ended before it was read. The folder
     * stays: a camera still open can be what starts the app, to save into it.
     */
    fun clearLeftovers(context: Context) {
        cameraFile(context).delete()
    }
}

/** Long enough for any picker to close; the answer never hangs on it. */
private const val WINDOW_FOCUS_WAIT_MS = 2_000L

/**
 * Gets a picture from the system's own screens; the answer always comes, a
 * given-up picker included. The photo picker runs outside the app, so no
 * access to the library is asked for.
 */
@Composable
internal fun rememberImageSearchPicker(onOutcome: (ImageSearchOutcome) -> Unit): (ImageSearchSource) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentOnOutcome by rememberUpdatedState(onOutcome)
    val window = LocalWindowInfo.current

    // One picture at a time: a new pick drops the last one, whether it is still
    // being read or already waits to be handed over.
    var pending by remember { mutableStateOf<Job?>(null) }

    // The picker answers before this window has its focus back, and until then
    // Android ignores what is asked of the keyboard.
    fun answer(outcome: ImageSearchOutcome) {
        pending = scope.launch {
            withTimeoutOrNull(WINDOW_FOCUS_WAIT_MS) {
                snapshotFlow { window.isWindowFocused }.first { it }
            }
            currentOnOutcome(outcome)
        }
    }

    fun read(uri: Uri?, then: () -> Unit = {}) {
        pending = scope.launch {
            val jpeg = try {
                uri?.let { withContext(Dispatchers.IO) { ImageSearchPictures.jpeg(context, it) } }
            } finally {
                then()
            }
            answer(jpeg?.let(ImageSearchOutcome::Picked) ?: ImageSearchOutcome.Failed)
        }
    }

    val library = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) answer(ImageSearchOutcome.Cancelled) else read(uri)
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val file = ImageSearchPictures.cameraFile(context)
        if (taken) {
            read(Uri.fromFile(file)) { file.delete() }
        } else {
            file.delete()
            answer(ImageSearchOutcome.Cancelled)
        }
    }

    fun openCamera() {
        val file = ImageSearchPictures.cameraFile(context)
        try {
            camera.launch(FileProvider.getUriForFile(context, "${context.packageName}.photos", file))
        } catch (_: ActivityNotFoundException) {
            answer(ImageSearchOutcome.Failed)
        }
    }

    // The app holds the camera permission for websites, and Android then wants
    // it granted for the camera app's photo as well.
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) openCamera() else answer(ImageSearchOutcome.CameraOff)
    }

    return remember(library, camera, permission) {
        { source ->
            pending?.cancel()
            when (source) {
                ImageSearchSource.LIBRARY -> try {
                    library.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                } catch (_: ActivityNotFoundException) {
                    answer(ImageSearchOutcome.Failed)
                }
                ImageSearchSource.CAMERA -> {
                    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                        PackageManager.PERMISSION_GRANTED
                    if (granted) openCamera() else permission.launch(Manifest.permission.CAMERA)
                }
                ImageSearchSource.CLIPBOARD -> read(ImageSearchPictures.clipboardImage(context))
            }
        }
    }
}
