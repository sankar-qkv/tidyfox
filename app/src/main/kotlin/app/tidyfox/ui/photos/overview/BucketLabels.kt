package app.tidyfox.ui.photos.overview

import androidx.annotation.StringRes
import app.tidyfox.R
import app.tidyfox.core.model.photo.Bucket

@get:StringRes
internal val Bucket.labelRes: Int
    get() = when (this) {
        Bucket.CAMERA -> R.string.bucket_camera
        Bucket.SCREENSHOTS -> R.string.bucket_screenshots
        Bucket.WHATSAPP -> R.string.bucket_whatsapp
        Bucket.TELEGRAM -> R.string.bucket_telegram
        Bucket.DOWNLOADS -> R.string.bucket_downloads
        Bucket.DOCUMENTS -> R.string.bucket_documents
        Bucket.OTHER -> R.string.bucket_other
    }
