package com.realfacecamera

import android.Manifest
import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ContentUris
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Outline
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.Size
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.text.SimpleDateFormat
import java.util.Locale

class MainActivity : ComponentActivity() {
    private lateinit var previewView: PreviewView
    private lateinit var statusBadge: TextView
    private lateinit var bottomPanel: LinearLayout
    private lateinit var chromeToggleButton: Button
    private lateinit var realButton: Button
    private lateinit var mirrorButton: Button
    private lateinit var switchButton: Button
    private lateinit var photoButton: Button
    private lateinit var videoButton: Button
    private lateinit var galleryButton: ImageButton

    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null
    private var lastMediaUri: Uri? = null
    private var lastMediaMimeType: String? = null
    private var lensFacing = CameraSelector.LENS_FACING_FRONT
    private var mirrorMode = false
    private var chromeVisible = true

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            if (result[Manifest.permission.CAMERA] == true) {
                startCamera()
            } else {
                showMessage("카메라 권한이 필요합니다.")
            }
            refreshLatestMediaThumbnail()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()

        if (hasCameraPermission()) {
            startCamera()
            if (!hasReadMediaPermission() || !hasAudioPermission()) {
                permissionLauncher.launch(requiredPermissions())
            }
        } else {
            permissionLauncher.launch(requiredPermissions())
        }
    }

    override fun onResume() {
        super.onResume()
        refreshLatestMediaThumbnail()
    }

    private fun buildUi() {
        val root = FrameLayout(this).apply {
            setBackgroundColor(0xFF101820.toInt())
        }

        previewView = PreviewView(this).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
        root.addView(
            previewView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )

        statusBadge = TextView(this).apply {
            text = "실제 보기"
            setTextColor(0xFFF5F7F7.toInt())
            textSize = 13f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(dp(4), dp(2), dp(4), dp(2))
            setShadowLayer(5f, 0f, 2f, 0xCC000000.toInt())
            background = transparentDrawable()
        }
        root.addView(
            statusBadge,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.START,
            ).apply {
                topMargin = dp(18)
                leftMargin = dp(16)
            },
        )

        chromeToggleButton = Button(this).apply {
            text = ""
            contentDescription = "화면 표시 숨기기"
            minWidth = 0
            minHeight = 0
            minimumWidth = 0
            minimumHeight = 0
            setPadding(0, 0, 0, 0)
            background = outlinedSquareDrawable()
        }
        root.addView(
            chromeToggleButton,
            FrameLayout.LayoutParams(dp(30), dp(30), Gravity.TOP or Gravity.END).apply {
                topMargin = dp(16)
                rightMargin = dp(16)
            },
        )

        bottomPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(4), dp(10), dp(10))
            setBackgroundColor(0x00000000)
        }
        ViewCompat.setOnApplyWindowInsetsListener(bottomPanel) { view, insets ->
            val navBars = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            view.setPadding(dp(10), dp(4), dp(10), dp(10) + navBars.bottom)
            insets
        }

        val modeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        realButton = modeButton("실제 보기", true)
        mirrorButton = modeButton("거울 보기", false)
        modeRow.addView(realButton, textButtonParams())
        modeRow.addView(mirrorButton, textButtonParams(leftMargin = dp(18)))
        bottomPanel.addView(modeRow)

        val actionRow = LinearLayout(this).apply {
            setBaselineAligned(false)
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, 0)
        }
        switchButton = roundButton("⟳")
        photoButton = roundButton("").apply {
            contentDescription = "사진 촬영"
            background = ovalDrawable(0xFFF5F7F7.toInt())
        }
        videoButton = roundButton("■").apply {
            textSize = 28f
            setTextColor(0xFFFF7B6C.toInt())
            contentDescription = "동영상 녹화"
        }
        galleryButton = galleryButton()

        actionRow.addView(actionSlot(switchButton, dp(52)), slotParams())
        actionRow.addView(actionSlot(photoButton, dp(33)), slotParams())
        actionRow.addView(actionSlot(videoButton, dp(52)), slotParams())
        actionRow.addView(actionSlot(galleryButton, dp(52)), slotParams())
        bottomPanel.addView(actionRow)

        root.addView(
            bottomPanel,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM,
            ),
        )

        realButton.setOnClickListener { setMirrorMode(false) }
        mirrorButton.setOnClickListener { setMirrorMode(true) }
        switchButton.setOnClickListener { switchCamera() }
        photoButton.setOnClickListener { takePhoto() }
        videoButton.setOnClickListener { toggleVideoRecording() }
        galleryButton.setOnClickListener { openGalleryApp() }
        chromeToggleButton.setOnClickListener { toggleChromeVisibility() }

        setContentView(root)
        ViewCompat.requestApplyInsets(bottomPanel)
    }

    private fun toggleChromeVisibility() {
        chromeVisible = !chromeVisible
        statusBadge.visibility = if (chromeVisible) View.VISIBLE else View.GONE
        bottomPanel.visibility = if (chromeVisible) View.VISIBLE else View.GONE
        chromeToggleButton.contentDescription = if (chromeVisible) "화면 표시 숨기기" else "화면 표시 보이기"
    }

    private fun startCamera() {
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener(
            {
                val cameraProvider = providerFuture.get()
                val cameraSelector = CameraSelector.Builder()
                    .requireLensFacing(lensFacing)
                    .build()
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }
                val recorder = Recorder.Builder()
                    .setQualitySelector(QualitySelector.from(Quality.FHD))
                    .build()

                imageCapture = ImageCapture.Builder().build()
                videoCapture = VideoCapture.withOutput(recorder)

                try {
                    cameraProvider.unbindAll()
                    cameraProvider.bindToLifecycle(this, cameraSelector, preview, imageCapture, videoCapture)
                    applyPreviewTransform()
                } catch (error: Exception) {
                    showMessage("카메라를 시작할 수 없습니다.")
                }
            },
            ContextCompat.getMainExecutor(this),
        )
    }

    private fun takePhoto() {
        val capture = imageCapture ?: return
        capture.takePicture(
            ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    try {
                        val bitmap = image.toBitmap()
                        val transformed = bitmap.transform(
                            rotationDegrees = image.imageInfo.rotationDegrees,
                            mirror = mirrorMode && lensFacing == CameraSelector.LENS_FACING_FRONT,
                        )
                        val uri = saveBitmapToGallery(transformed)
                        updateRecentMedia(uri, "image/jpeg", transformed)
                        refreshLatestMediaThumbnail()
                        showMessage("사진이 갤러리에 저장되었습니다.")
                    } catch (error: Exception) {
                        showMessage("사진 저장에 실패했습니다.")
                    } finally {
                        image.close()
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    showMessage("사진 저장에 실패했습니다.")
                }
            },
        )
    }

    @SuppressLint("MissingPermission")
    private fun toggleVideoRecording() {
        val capture = videoCapture ?: return
        val currentRecording = activeRecording

        if (currentRecording != null) {
            currentRecording.stop()
            activeRecording = null
            return
        }

        val name = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(System.currentTimeMillis())
        val contentValues = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "RealFace_$name.mp4")
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/RealFaceCamera")
        }
        val outputOptions = MediaStoreOutputOptions.Builder(
            contentResolver,
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
        ).setContentValues(contentValues).build()

        val pendingRecording = capture.output.prepareRecording(this, outputOptions)
        val recordingWithAudio = if (hasAudioPermission()) pendingRecording.withAudioEnabled() else pendingRecording

        activeRecording = recordingWithAudio.start(ContextCompat.getMainExecutor(this)) { event ->
            when (event) {
                is VideoRecordEvent.Start -> {
                    videoButton.text = "■"
                    videoButton.background = transparentDrawable()
                    videoButton.setTextColor(0xFFFF7B6C.toInt())
                    photoButton.isEnabled = false
                    switchButton.isEnabled = false
                    photoButton.alpha = 0.45f
                    switchButton.alpha = 0.45f
                    setStatus("녹화 중")
                }

                is VideoRecordEvent.Finalize -> {
                    activeRecording = null
                    videoButton.text = "■"
                    videoButton.background = transparentDrawable()
                    videoButton.setTextColor(0xFFFF7B6C.toInt())
                    photoButton.isEnabled = true
                    switchButton.isEnabled = true
                    photoButton.alpha = 1f
                    switchButton.alpha = 1f
                    setStatus(if (mirrorMode) "거울 보기" else "실제 보기")
                    if (event.hasError()) {
                        showMessage("동영상 저장에 실패했습니다.")
                    } else {
                        updateRecentMedia(event.outputResults.outputUri, "video/*")
                        refreshLatestMediaThumbnail()
                        showMessage("동영상이 갤러리에 저장되었습니다.")
                    }
                }
            }
        }
    }

    private fun saveBitmapToGallery(bitmap: Bitmap): Uri {
        val name = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(System.currentTimeMillis())
        val contentValues = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "RealFace_$name.jpg")
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/RealFaceCamera")
        }
        val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues)
            ?: throw IllegalStateException("MediaStore insert failed")
        contentResolver.openOutputStream(uri)?.use { output ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 95, output)
        } ?: throw IllegalStateException("Image output stream failed")
        return uri
    }

    private fun setMirrorMode(enabled: Boolean) {
        if (activeRecording != null) {
            showMessage("녹화 중에는 보기 모드를 바꿀 수 없습니다.")
            return
        }
        mirrorMode = enabled
        setStatus(if (mirrorMode) "거울 보기" else "실제 보기")
        realButton.background = modeBackground(!mirrorMode)
        mirrorButton.background = modeBackground(mirrorMode)
        realButton.setTextColor(if (!mirrorMode) 0xFFFFCF5A.toInt() else 0xFFF5F7F7.toInt())
        mirrorButton.setTextColor(if (mirrorMode) 0xFFFFCF5A.toInt() else 0xFFF5F7F7.toInt())
        applyPreviewTransform()
        if (hasCameraPermission()) startCamera()
    }

    private fun switchCamera() {
        if (activeRecording != null) {
            showMessage("녹화 중에는 카메라를 전환할 수 없습니다.")
            return
        }
        lensFacing = if (lensFacing == CameraSelector.LENS_FACING_FRONT) {
            CameraSelector.LENS_FACING_BACK
        } else {
            CameraSelector.LENS_FACING_FRONT
        }
        if (hasCameraPermission()) startCamera()
    }

    private fun applyPreviewTransform() {
        previewView.scaleX = when {
            lensFacing != CameraSelector.LENS_FACING_FRONT -> 1f
            mirrorMode -> 1f
            else -> -1f
        }
    }

    private fun hasCameraPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private fun hasAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun hasReadMediaPermission(): Boolean {
        val granted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }
        return granted
    }

    private fun setStatus(message: String) {
        statusBadge.text = message
    }

    private fun showMessage(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun requiredPermissions(): Array<String> {
        val mediaPermissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        return arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO, *mediaPermissions)
    }

    private fun openLatestMedia() {
        val latest = queryLatestMedia()
        if (latest != null) {
            updateRecentMedia(latest.uri, latest.mimeType)
            if (tryStartIntent(mediaViewIntent(latest.uri, latest.openMimeType).apply {
                    setPackage("com.sec.android.gallery3d")
                })
            ) return
            if (tryStartIntent(mediaViewIntent(latest.uri, null).apply {
                    setPackage("com.sec.android.gallery3d")
                })
            ) return
            if (tryStartChooser(mediaViewIntent(latest.uri, latest.openMimeType))) return
            if (tryStartChooser(mediaViewIntent(latest.uri, null))) return
        }

        if (tryOpenSamsungGalleryApp()) return
        if (tryStartIntent(galleryMainIntent())) return
        if (tryStartChooser(galleryMainIntent())) return

        showMessage("갤러리 앱을 열 수 없습니다.")
    }

    private fun openGalleryApp() {
        refreshLatestMediaThumbnail()

        if (tryOpenSamsungGalleryApp()) return
        if (tryStartIntent(galleryMainIntent())) return
        if (tryStartChooser(galleryMainIntent())) return

        showMessage("갤러리 앱을 열 수 없습니다.")
    }

    private fun tryOpenSamsungGalleryApp(): Boolean {
        val intent = packageManager.getLaunchIntentForPackage("com.sec.android.gallery3d") ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return tryStartIntent(intent)
    }

    private fun galleryMainIntent(): Intent =
        Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_APP_GALLERY)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    private fun tryStartIntent(intent: Intent): Boolean =
        try {
            startActivity(intent)
            true
        } catch (error: Exception) {
            false
        }

    private fun tryStartChooser(intent: Intent): Boolean =
        try {
            startActivity(Intent.createChooser(intent, "갤러리 앱으로 보기"))
            true
        } catch (error: Exception) {
            false
        }

    private fun mediaViewIntent(uri: Uri, mimeType: String?): Intent =
        Intent(Intent.ACTION_VIEW).apply {
            if (mimeType == null) {
                data = uri
            } else {
                setDataAndType(uri, mimeType)
            }
            addCategory(Intent.CATEGORY_DEFAULT)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = ClipData.newUri(contentResolver, "captured media", uri)
        }

    private fun updateRecentMedia(uri: Uri, mimeType: String, bitmap: Bitmap? = null) {
        lastMediaUri = uri
        lastMediaMimeType = mimeType
        galleryButton.isEnabled = true
        galleryButton.alpha = 1f
        galleryButton.clearColorFilter()

        val thumbnail = when {
            bitmap != null -> bitmap.centerCrop(dp(58), dp(58))
            else -> createMediaThumbnail(uri, mimeType)
        }

        if (thumbnail != null) {
            galleryButton.setImageBitmap(thumbnail)
        } else {
            galleryButton.setImageURI(uri)
        }
    }

    private fun refreshLatestMediaThumbnail() {
        queryLatestMedia()?.let {
            updateRecentMedia(it.uri, it.mimeType)
        } ?: resetRecentMedia()
    }

    private fun queryLatestMedia(): MediaItem? {
        if (!hasReadMediaPermission()) {
            val uri = lastMediaUri
            val mimeType = lastMediaMimeType
            return if (uri != null && mimeType != null && mediaExists(uri)) MediaItem(uri, mimeType) else null
        }

        val collection = MediaStore.Files.getContentUri("external")
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.MEDIA_TYPE,
            MediaStore.Files.FileColumns.MIME_TYPE,
        )
        val selection = "${MediaStore.Files.FileColumns.MEDIA_TYPE}=? OR ${MediaStore.Files.FileColumns.MEDIA_TYPE}=?"
        val selectionArgs = arrayOf(
            MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
            MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString(),
        )
        val sortOrder = "${MediaStore.Files.FileColumns.DATE_ADDED} DESC"

        contentResolver.query(collection, projection, selection, selectionArgs, sortOrder)?.use { cursor ->
            if (!cursor.moveToFirst()) return null
            val id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID))
            val mediaType = cursor.getInt(cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE))
            val mimeType = cursor.getString(cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MIME_TYPE))
                ?: if (mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO) "video/*" else "image/*"
            val baseUri = if (mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO) {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            } else {
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            }
            return MediaItem(ContentUris.withAppendedId(baseUri, id), mimeType)
        }

        return null
    }

    private fun createMediaThumbnail(uri: Uri, mimeType: String): Bitmap? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                contentResolver.loadThumbnail(uri, Size(dp(58), dp(58)), null)
            } catch (error: Exception) {
                if (mimeType.startsWith("video/")) createVideoThumbnail(uri) else null
            }
        } else {
            if (mimeType.startsWith("video/")) createVideoThumbnail(uri) else null
        }

    private data class MediaItem(
        val uri: Uri,
        val mimeType: String,
    ) {
        val openMimeType: String
            get() = when {
                mimeType.startsWith("video/") -> "video/*"
                mimeType.startsWith("image/") -> "image/*"
                else -> mimeType
            }
    }

    private fun clearRecentMediaIfMissing() {
        val uri = lastMediaUri ?: return
        if (!mediaExists(uri)) resetRecentMedia()
    }

    private fun resetRecentMedia() {
        lastMediaUri = null
        lastMediaMimeType = null
        galleryButton.setImageResource(android.R.drawable.ic_menu_gallery)
        galleryButton.setColorFilter(0xFFA7B3B4.toInt())
        galleryButton.isEnabled = true
        galleryButton.alpha = 1f
    }

    private fun mediaExists(uri: Uri): Boolean =
        try {
            contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } == true
        } catch (error: Exception) {
            false
        }

    private fun modeButton(label: String, active: Boolean): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            minWidth = 0
            minHeight = 0
            minimumWidth = 0
            minimumHeight = 0
            includeFontPadding = false
            textSize = 14f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(if (active) 0xFFFFCF5A.toInt() else 0xFFF5F7F7.toInt())
            setPadding(dp(4), dp(2), dp(4), dp(2))
            setShadowLayer(5f, 0f, 2f, 0xCC000000.toInt())
            background = modeBackground(active)
        }

    private fun roundButton(label: String): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 28f
            minWidth = 0
            minHeight = 0
            minimumWidth = 0
            minimumHeight = 0
            includeFontPadding = false
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 0)
            setTextColor(0xFFF5F7F7.toInt())
            setShadowLayer(6f, 0f, 2f, 0xCC000000.toInt())
            background = transparentDrawable()
        }

    private fun galleryButton(): ImageButton =
        ImageButton(this).apply {
            contentDescription = "최근 촬영 확인"
            scaleType = ImageView.ScaleType.CENTER
            setPadding(0, 0, 0, 0)
            background = transparentDrawable()
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setOval(0, 0, view.width, view.height)
                }
            }
            setColorFilter(0xFFA7B3B4.toInt())
            setImageResource(android.R.drawable.ic_menu_gallery)
            isEnabled = true
            alpha = 1f
        }

    @Suppress("UNUSED_PARAMETER")
    private fun modeBackground(active: Boolean) =
        transparentDrawable()

    private fun transparentDrawable(): android.graphics.drawable.GradientDrawable =
        roundedDrawable(0x00000000, 0)

    private fun roundedDrawable(color: Int, radius: Int): android.graphics.drawable.GradientDrawable =
        android.graphics.drawable.GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius.toFloat()
        }

    private fun ovalDrawable(color: Int): android.graphics.drawable.GradientDrawable =
        android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.OVAL
            setColor(color)
        }

    private fun outlinedSquareDrawable(): android.graphics.drawable.GradientDrawable =
        android.graphics.drawable.GradientDrawable().apply {
            setColor(0x00000000)
            setStroke(dp(2), 0xFFF5F7F7.toInt())
            cornerRadius = dp(2).toFloat()
        }

    private fun rowWeightParams(leftMargin: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(0, dp(48), 1f).apply {
            this.leftMargin = leftMargin
        }

    private fun textButtonParams(leftMargin: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            dp(24),
        ).apply {
            this.leftMargin = leftMargin
        }

    private fun actionSlot(view: View, childSize: Int): FrameLayout =
        FrameLayout(this).apply {
            clipChildren = false
            clipToPadding = false
            addView(
                view,
                FrameLayout.LayoutParams(childSize, childSize, Gravity.CENTER),
            )
        }

    private fun slotParams(): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(dp(64), dp(52))

    private fun fixedParams(size: Int, leftMargin: Int = 0, rightMargin: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(size, size).apply {
            this.leftMargin = leftMargin
            this.rightMargin = rightMargin
        }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun Bitmap.transform(rotationDegrees: Int, mirror: Boolean): Bitmap {
        val matrix = Matrix().apply {
            postRotate(rotationDegrees.toFloat())
            if (mirror) postScale(-1f, 1f)
        }
        return Bitmap.createBitmap(this, 0, 0, width, height, matrix, true)
    }

    private fun Bitmap.centerCrop(targetWidth: Int, targetHeight: Int): Bitmap {
        val scale = maxOf(targetWidth.toFloat() / width, targetHeight.toFloat() / height)
        val scaledWidth = (width * scale).toInt()
        val scaledHeight = (height * scale).toInt()
        val scaled = Bitmap.createScaledBitmap(this, scaledWidth, scaledHeight, true)
        val left = ((scaledWidth - targetWidth) / 2).coerceAtLeast(0)
        val top = ((scaledHeight - targetHeight) / 2).coerceAtLeast(0)
        return Bitmap.createBitmap(scaled, left, top, targetWidth, targetHeight)
    }

    private fun createVideoThumbnail(uri: Uri): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(this, uri)
            retriever.getFrameAtTime(0)?.centerCrop(dp(58), dp(58))
        } catch (error: Exception) {
            null
        } finally {
            retriever.release()
        }
    }
}
