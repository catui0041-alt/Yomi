package app.yomi.extensions

import org.junit.Assert.assertThrows
import org.junit.Test

class ExtensionPolicyTest {

    private val cert = ExtensionTrust.KEIYOUSHI
    private val otherCert = "00".repeat(32)

    @Test
    fun firstInstallIsAcceptedAndPinsCertificate() {
        // No existing record: any non-blank certificate starts the pin.
        ExtensionPolicy.validateUpdate(
            existingVersionCode = null,
            existingCert = null,
            newVersionCode = 1L,
            newCert = cert,
        )
    }

    @Test
    fun sameCertificateUpgradeIsAccepted() {
        ExtensionPolicy.validateUpdate(
            existingVersionCode = 106002L,
            existingCert = cert,
            newVersionCode = 106003L,
            newCert = cert.uppercase(),
        )
    }

    @Test
    fun sameCertificateSameVersionIsAccepted() {
        ExtensionPolicy.validateUpdate(
            existingVersionCode = 106002L,
            existingCert = cert,
            newVersionCode = 106002L,
            newCert = cert,
        )
    }

    @Test
    fun certificateMismatchIsRejected() {
        assertThrows(SecurityException::class.java) {
            ExtensionPolicy.validateUpdate(
                existingVersionCode = 1L,
                existingCert = cert,
                newVersionCode = 2L,
                newCert = otherCert,
            )
        }
    }

    @Test
    fun certificateMismatchIsRejectedEvenWithoutVersionInfo() {
        assertThrows(SecurityException::class.java) {
            ExtensionPolicy.validateUpdate(
                existingVersionCode = null,
                existingCert = cert,
                newVersionCode = 1L,
                newCert = otherCert,
            )
        }
    }

    @Test
    fun downgradeIsRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            ExtensionPolicy.validateUpdate(
                existingVersionCode = 106002L,
                existingCert = cert,
                newVersionCode = 106001L,
                newCert = cert,
            )
        }
    }

    @Test
    fun mismatchTakesPrecedenceOverDowngrade() {
        assertThrows(SecurityException::class.java) {
            ExtensionPolicy.validateUpdate(
                existingVersionCode = 10L,
                existingCert = cert,
                newVersionCode = 9L,
                newCert = otherCert,
            )
        }
    }
}
