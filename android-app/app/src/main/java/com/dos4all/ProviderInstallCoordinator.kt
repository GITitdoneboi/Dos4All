package com.dos4all

import java.io.File
import java.nio.file.Files

internal data class ProviderInstallPackage(
    val file: File,
    val dosboxConf: String,
    val stripSelectedBank: Boolean = false,
    val deleteAfterUse: Boolean = false
)

/**
 * Owns the non-UI part of saving a provider game into the installed library.
 *
 * The activity supplies acquisition/progress/approval callbacks and remains responsible
 * for cancellation generation and UI state. This class sequences acquisition, installation
 * and temporary-source cleanup.
 */
internal class ProviderInstallCoordinator(
    private val installer: InstalledGameInstaller
) {
    fun install(
        id: String,
        title: String,
        sourceLabel: String,
        load: (
            (Long, Long) -> Unit,
            () -> Boolean,
            (HostedArchiveLoader.LargeDownloadWarning) -> Boolean
        ) -> ProviderInstallPackage,
        isCancelled: () -> Boolean,
        onProgress: (Long, Long) -> Unit,
        approveLargeDownload: (HostedArchiveLoader.LargeDownloadWarning) -> Boolean,
        onPackageReady: () -> Unit
    ): InstalledGame? {
        val pack = load(onProgress, isCancelled, approveLargeDownload)
        try {
            if (isCancelled()) return null
            onPackageReady()
            return installer.install(
                id,
                title,
                sourceLabel,
                pack.file,
                pack.dosboxConf,
                pack.stripSelectedBank,
                isCancelled
            )
        } finally {
            if (pack.deleteAfterUse) Files.deleteIfExists(pack.file.toPath())
        }
    }
}
