package com.rootminusone8004.cardex.ui

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.format.DateUtils
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.rootminusone8004.cardex.R
import com.rootminusone8004.cardex.databinding.ActivitySyncBinding
import com.rootminusone8004.cardex.sync.CardSync
import com.rootminusone8004.cardex.sync.SyncException
import com.rootminusone8004.cardex.sync.SyncSettings
import com.rootminusone8004.cardex.util.applySystemBarInsets
import kotlinx.coroutines.launch

/** Connects Cardex to a git repository, and shows and controls syncing with it. */
class SyncActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySyncBinding
    private val settings by lazy { SyncSettings(this) }
    private var connecting = false
    private var working = false
    private var waiting = false

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> render() }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivitySyncBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applySystemBarInsets(binding.root, includeIme = true)
        binding.btnBack.setOnClickListener { finish() }

        if (!CardSync.supported) {
            binding.tvIntro.setText(R.string.sync_unsupported)
            binding.layoutSetup.isVisible = false
            binding.layoutConnected.isVisible = false
            return
        }

        binding.btnConnect.setOnClickListener { connect() }
        binding.btnSyncNow.setOnClickListener { CardSync.syncNow(this) }
        binding.btnDisconnect.setOnClickListener { confirmDisconnect() }
        binding.switchAuto.isChecked = settings.autoSync
        binding.switchAuto.setOnCheckedChangeListener { _, on ->
            settings.autoSync = on
            if (on) CardSync.scheduleAuto(this)
        }
        WorkManager.getInstance(this).getWorkInfosForUniqueWorkLiveData(CardSync.WORK_NOW).observe(this) { infos ->
            working = infos.any { it.state == WorkInfo.State.RUNNING }
            waiting = infos.any { it.state == WorkInfo.State.ENQUEUED }
            render()
        }
        render()
    }

    override fun onStart() {
        super.onStart()
        settings.prefs.registerOnSharedPreferenceChangeListener(prefsListener)
        render()
    }

    override fun onStop() {
        super.onStop()
        settings.prefs.unregisterOnSharedPreferenceChangeListener(prefsListener)
    }

    private fun render() {
        if (!CardSync.supported) return
        val connected = settings.connected
        binding.layoutSetup.isVisible = !connected
        binding.layoutConnected.isVisible = connected
        binding.progress.visibility = if (connecting || working) android.view.View.VISIBLE else android.view.View.INVISIBLE
        binding.btnConnect.isEnabled = !connecting
        binding.btnSyncNow.isEnabled = !working && !waiting
        binding.btnDisconnect.isEnabled = !working
        if (!connected) return

        binding.tvRepo.text = settings.url
        binding.tvBranch.text = getString(R.string.sync_branch_value, settings.branch)
        val error = settings.lastError
        binding.tvStatus.setTextColor(
            ContextCompat.getColor(this, if (error != null && !working) R.color.status_red else R.color.textSecondary)
        )
        binding.tvStatus.text = when {
            working -> getString(R.string.sync_running)
            waiting -> getString(R.string.sync_waiting)
            error != null -> getString(R.string.sync_failed, message(this, error, settings.lastErrorDetail))
            settings.lastSyncAt == 0L -> getString(R.string.sync_never)
            else -> getString(
                R.string.sync_last,
                DateUtils.formatDateTime(
                    this, settings.lastSyncAt,
                    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH,
                ),
                settings.lastReceived,
                settings.lastSent,
            )
        }
    }

    private fun connect() {
        val url = text(binding.etUrl.text).trim().removeSuffix("/")
        val branch = text(binding.etBranch.text).trim().ifEmpty { SyncSettings.DEFAULT_BRANCH }
        val username = text(binding.etUsername.text).trim()
        val token = text(binding.etToken.text).trim()
        val pass = binding.etPassphrase.text
        val pass2 = binding.etPassphrase2.text

        val uri = Uri.parse(url)
        binding.tilUrl.error = when {
            uri.scheme != "https" || uri.host.isNullOrBlank() -> getString(R.string.error_url)
            uri.userInfo != null -> getString(R.string.error_url_credentials)
            else -> null
        }
        binding.tilBranch.error = if (branch.any { it.isWhitespace() || it in "~^:?*[\\" }) getString(R.string.error_branch) else null
        binding.tilUsername.error = if (username.isEmpty()) getString(R.string.error_required) else null
        binding.tilToken.error = if (token.isEmpty()) getString(R.string.error_required) else null
        binding.tilPassphrase.error = if ((pass?.length ?: 0) < MIN_PASSPHRASE) getString(R.string.error_passphrase_short) else null
        binding.tilPassphrase2.error = if (text(pass) != text(pass2)) getString(R.string.error_passphrase_mismatch) else null
        val tils = listOf(binding.tilUrl, binding.tilBranch, binding.tilUsername, binding.tilToken, binding.tilPassphrase, binding.tilPassphrase2)
        if (tils.any { it.error != null }) return

        val chars = CharArray(pass!!.length).also { pass.getChars(0, pass.length, it, 0) }
        connecting = true
        render()
        lifecycleScope.launch {
            try {
                val outcome = CardSync.connect(
                    this@SyncActivity, CardSync.Setup(url, branch, username, token, chars),
                )
                listOf(binding.etToken, binding.etPassphrase, binding.etPassphrase2).forEach { it.text?.clear() }
                Snackbar.make(binding.root, getString(R.string.sync_done, outcome.received, outcome.sent), Snackbar.LENGTH_LONG).show()
            } catch (e: SyncException) {
                MaterialAlertDialogBuilder(this@SyncActivity)
                    .setTitle(R.string.sync_connect_failed)
                    .setMessage(message(this@SyncActivity, e.reason, e.message))
                    .setPositiveButton(android.R.string.ok, null)
                    .show()
            } finally {
                connecting = false
                render()
            }
        }
    }

    private fun confirmDisconnect() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.disconnect_title)
            .setMessage(R.string.disconnect_body)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.action_disconnect) { _, _ ->
                CardSync.disconnect(this)
                render()
            }
            .show()
    }

    private fun text(e: Editable?) = e?.toString().orEmpty()

    companion object {
        private const val MIN_PASSPHRASE = 8

        fun message(context: Context, reason: SyncException.Reason, detail: String?): String = when (reason) {
            SyncException.Reason.AUTH -> context.getString(R.string.sync_error_auth)
            SyncException.Reason.NOT_FOUND -> context.getString(R.string.sync_error_not_found)
            SyncException.Reason.NETWORK -> context.getString(R.string.sync_error_network)
            SyncException.Reason.WRONG_PASSPHRASE -> context.getString(R.string.sync_error_wrong_passphrase)
            SyncException.Reason.PASSPHRASE_CHANGED -> context.getString(R.string.sync_error_passphrase_changed)
            SyncException.Reason.UNSUPPORTED -> context.getString(R.string.sync_error_unsupported)
            SyncException.Reason.CORRUPT -> context.getString(R.string.sync_error_corrupt, detail.orEmpty())
            SyncException.Reason.BUSY -> context.getString(R.string.sync_error_busy)
            SyncException.Reason.OTHER -> context.getString(R.string.sync_error_other, detail.orEmpty())
        }
    }
}
