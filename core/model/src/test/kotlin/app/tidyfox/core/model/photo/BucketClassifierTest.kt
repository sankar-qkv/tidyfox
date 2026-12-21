package app.tidyfox.core.model.photo

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

class BucketClassifierTest {

    private fun assertBuckets(vararg cases: Pair<String?, Bucket>) {
        for ((path, expected) in cases) {
            assertWithMessage("classify(\"$path\")")
                .that(BucketClassifier.classify(path))
                .isEqualTo(expected)
        }
    }

    @Test
    fun cameraFolders() = assertBuckets(
        "DCIM/Camera/" to Bucket.CAMERA,
        "DCIM/Camera/Raw/" to Bucket.CAMERA,
        "dcim/camera/" to Bucket.CAMERA,
        "DCIM/100ANDRO/" to Bucket.CAMERA,
        "DCIM/100MEDIA/" to Bucket.CAMERA,
        "DCIM/101_PANA/" to Bucket.CAMERA,
    )

    @Test
    fun foldersThatOnlyMentionCameraAreNotCamera() = assertBuckets(
        "DCIM/Camera360/" to Bucket.OTHER,
        "DCIM/CameraPlus/" to Bucket.OTHER,
        "Pictures/Camera/" to Bucket.OTHER,
        "Pictures/CameraRoll/" to Bucket.OTHER,
        "DCIM/" to Bucket.OTHER,
        "DCIM/Snapseed/" to Bucket.OTHER,
    )

    @Test
    fun screenshotFolders() = assertBuckets(
        "Pictures/Screenshots/" to Bucket.SCREENSHOTS,
        "DCIM/Screenshots/" to Bucket.SCREENSHOTS,
        "Pictures/Screenshot/" to Bucket.SCREENSHOTS,
        "Pictures/Screenshots/Chrome/" to Bucket.SCREENSHOTS,
    )

    @Test
    fun foldersThatOnlyMentionScreenshotsAreNotScreenshots() = assertBuckets(
        "Pictures/MyScreenshots/" to Bucket.OTHER,
        "Download/Screenshots/" to Bucket.DOWNLOADS,
        "Movies/Screen recordings/" to Bucket.OTHER,
    )

    @Test
    fun whatsappFolders() = assertBuckets(
        "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/" to Bucket.WHATSAPP,
        "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/Sent/" to Bucket.WHATSAPP,
        "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Video/Sent/" to Bucket.WHATSAPP,
        "Android/media/com.whatsapp.w4b/WhatsApp Business/Media/WhatsApp Business Images/" to Bucket.WHATSAPP,
        "WhatsApp/Media/WhatsApp Images/" to Bucket.WHATSAPP,
        "WhatsApp Business/Media/WhatsApp Business Images/" to Bucket.WHATSAPP,
        // Exports and saves into shared folders (seen on a Galaxy M34)
        "Movies/WhatsApp/" to Bucket.WHATSAPP,
        "Pictures/WhatsApp/" to Bucket.WHATSAPP,
        "Download/WhatsApp Business/" to Bucket.WHATSAPP,
    )

    @Test
    fun foldersThatOnlyMentionWhatsappAreNotWhatsapp() = assertBuckets(
        "Pictures/WhatsAppStickers/" to Bucket.OTHER,
        "DCIM/WhatsApp/" to Bucket.OTHER,
    )

    @Test
    fun telegramFolders() = assertBuckets(
        "Android/media/org.telegram.messenger/Telegram/Telegram Images/" to Bucket.TELEGRAM,
        "Android/media/org.telegram.messenger.web/Telegram/Telegram Video/" to Bucket.TELEGRAM,
        "Pictures/Telegram/" to Bucket.TELEGRAM,
        "Movies/Telegram/" to Bucket.TELEGRAM,
        "Download/Telegram/" to Bucket.TELEGRAM,
        "Telegram/Telegram Images/" to Bucket.TELEGRAM,
    )

    @Test
    fun chatAppsWinOverSharedFolders() = assertBuckets(
        "Download/Telegram/" to Bucket.TELEGRAM,
        "Documents/Telegram/" to Bucket.TELEGRAM,
    )

    @Test
    fun otherAppsUnderAndroidMediaAreOther() = assertBuckets(
        "Android/media/com.instagram.android/" to Bucket.OTHER,
        "Android/media/" to Bucket.OTHER,
    )

    @Test
    fun downloadAndDocumentFolders() = assertBuckets(
        "Download/" to Bucket.DOWNLOADS,
        "Download/Brave/" to Bucket.DOWNLOADS,
        "Downloads/" to Bucket.DOWNLOADS,
        "Documents/" to Bucket.DOCUMENTS,
        "Documents/Invoices/2026/" to Bucket.DOCUMENTS,
    )

    @Test
    fun messyPathsAreNormalized() = assertBuckets(
        "/DCIM/Camera" to Bucket.CAMERA,
        "DCIM//Camera//" to Bucket.CAMERA,
        "DCIM\\Camera\\" to Bucket.CAMERA,
        " DCIM / Camera / " to Bucket.CAMERA,
    )

    @Test
    fun missingOrUnknownPathsAreOther() = assertBuckets(
        null to Bucket.OTHER,
        "" to Bucket.OTHER,
        "/" to Bucket.OTHER,
        "Pictures/" to Bucket.OTHER,
        "Movies/" to Bucket.OTHER,
        "Pictures/Instagram/" to Bucket.OTHER,
    )
}
