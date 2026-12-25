package app.yomi.extensions

/**
 * Pure trust rules for installing and updating extension APKs.
 *
 * Kept apart from [ExtensionManager] so the rules can be tested on the JVM
 * without a Context, a PackageManager or a dex loader.
 */
object ExtensionPolicy {

    /**
     * Checks whether [newCert] / [newVersionCode] may replace an installed
     * extension. Null existing values mean a first install, which is accepted
     * and pins [newCert] in the stored record.
     *
     * @throws SecurityException when the signing certificate differs from the
     * pinned one.
     * @throws IllegalArgumentException when the version code goes backwards.
     */
    fun validateUpdate(
        existingVersionCode: Long?,
        existingCert: String?,
        newVersionCode: Long,
        newCert: String,
    ) {
        // First install: no certificate is pinned yet and no version exists.
        if (!existingCert.isNullOrBlank() && !existingCert.equals(newCert, ignoreCase = true)) {
            throw SecurityException(
                "The extension is signed with a different certificate than the installed version.",
            )
        }
        if (existingVersionCode != null && newVersionCode < existingVersionCode) {
            throw IllegalArgumentException(
                "This extension is older than the installed version " +
                    "($newVersionCode < $existingVersionCode).",
            )
        }
    }
}
