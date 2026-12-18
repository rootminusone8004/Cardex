package com.rootminusone8004.cardex.sync

import org.eclipse.jgit.lib.Config
import org.eclipse.jgit.storage.file.FileBasedConfig
import org.eclipse.jgit.storage.file.WindowCacheConfig
import org.eclipse.jgit.util.FS
import org.eclipse.jgit.util.SystemReader
import java.util.TimeZone

/**
 * Prepares JGit for Android: no git config files are read from the device (there are none, and
 * looking for them goes to places apps may not touch), and the monitoring JGit offers through
 * Java management APIs, which Android does not have, is switched off.
 */
object AndroidGit {

    @Volatile
    private var ready = false

    @Synchronized
    fun init() {
        if (ready) return
        SystemReader.setInstance(Reader)
        WindowCacheConfig().apply { setExposeStatsViaJmx(false) }.install()
        ready = true
    }

    private object Reader : SystemReader() {
        override fun getHostname() = "localhost"
        override fun getenv(variable: String?): String? = null
        override fun getProperty(key: String?): String? = key?.let(System::getProperty)
        override fun openUserConfig(parent: Config?, fs: FS?) = EmptyConfig(parent, fs)
        override fun openSystemConfig(parent: Config?, fs: FS?) = EmptyConfig(parent, fs)
        override fun openJGitConfig(parent: Config?, fs: FS?) = EmptyConfig(parent, fs)
        override fun getCurrentTime() = System.currentTimeMillis()
        override fun getTimezone(time: Long) = TimeZone.getDefault().getOffset(time) / 60_000
    }

    /** A config that lives only in memory. */
    private class EmptyConfig(parent: Config?, fs: FS?) : FileBasedConfig(parent, null, fs) {
        override fun load() = Unit
        override fun save() = Unit
        override fun isOutdated() = false
    }
}
