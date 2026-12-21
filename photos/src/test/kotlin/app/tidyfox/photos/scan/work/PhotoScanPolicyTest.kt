package app.tidyfox.photos.scan.work

import app.tidyfox.photos.scan.access.MediaAccess
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PhotoScanPolicyTest {

    private fun mustBeFull(
        requested: Boolean = false,
        access: MediaAccess = MediaAccess.FULL,
        lastScanAccess: MediaAccess? = MediaAccess.FULL,
        rulesVersion: Int = 2,
        lastScanRulesVersion: Int? = 2,
    ) = PhotoScanPolicy.mustBeFull(requested, access, lastScanAccess, rulesVersion, lastScanRulesVersion)

    @Test
    fun noScanWithoutAccess() {
        assertThat(PhotoScanPolicy.shouldScan(MediaAccess.DENIED)).isFalse()
        assertThat(PhotoScanPolicy.shouldScan(MediaAccess.PARTIAL)).isTrue()
        assertThat(PhotoScanPolicy.shouldScan(MediaAccess.FULL)).isTrue()
    }

    @Test
    fun unchangedFullAccessAllowsIncrementalScans() {
        assertThat(mustBeFull()).isFalse()
    }

    @Test
    fun firstEverScanIsFull() {
        assertThat(mustBeFull(lastScanAccess = null, lastScanRulesVersion = null)).isTrue()
    }

    @Test
    fun widenedAccessForcesAFullScan() {
        assertThat(mustBeFull(lastScanAccess = MediaAccess.PARTIAL)).isTrue()
    }

    @Test
    fun limitedAccessAlwaysScansFully() {
        assertThat(mustBeFull(access = MediaAccess.PARTIAL, lastScanAccess = MediaAccess.PARTIAL)).isTrue()
    }

    @Test
    fun anExplicitRequestForcesAFullScan() {
        assertThat(mustBeFull(requested = true)).isTrue()
    }

    @Test
    fun changedBucketRulesForceAFullScan() {
        assertThat(mustBeFull(rulesVersion = 2, lastScanRulesVersion = 1)).isTrue()
    }

    @Test
    fun scansFromBeforeRulesWereTrackedAreRedoneFully() {
        assertThat(mustBeFull(lastScanRulesVersion = null)).isTrue()
    }
}
