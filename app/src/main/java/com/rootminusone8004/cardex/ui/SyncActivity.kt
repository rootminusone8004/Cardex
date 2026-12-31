package com.rootminusone8004.cardex.ui

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.format.DateUtils
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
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
import com.rootminusone8004.cardex.sync.SyncOutcome
import com.rootminusone8004.cardex.sync.SyncSettings
import com.rootminusone8004.cardex.util.applySystemBarInsets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/** Connects Cardex to a git repository, and shows and controls syncing with it. */
class SyncActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySyncBinding
    private val settings by lazy { SyncSettings(this) }
    private var connecting = false
    /** A pull or push started here is running. */
    private var busy = false
    /** Automatic sync is running in the background. */
    private var working = false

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
        binding.switchEncrypt.setOnCheckedChangeListener { _, _ -> renderEncryption() }
        renderEncryption()
        binding.btnPull.setOnClickListener { pull() }
        binding.btnPush.setOnClickListener { push() }
        binding.btnDisconnect.setOnClickListener { confirmDisconnect() }
        binding.switchAuto.isChecked = settings.autoSync
        binding.switchAuto.setOnCheckedChangeListener { _, on ->
            settings.autoSync = on
            if (on) CardSync.scheduleAuto(this)
        }
        WorkManager.getInstance(this).getWorkInfosForUniqueWorkLiveData(CardSync.WORK_AUTO).observe(this) { infos ->
            working = infos.any { it.state == WorkInfo.State.RUNNING }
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
        val running = busy || working
        binding.progress.visibility = if (connecting || running) android.view.View.VISIBLE else android.view.View.INVISIBLE
        binding.btnConnect.isEnabled = !connecting
        binding.btnPull.isEnabled = !busy
        binding.btnPush.isEnabled = !busy
        binding.btnDisconnect.isEnabled = !running
        if (!connected) return

        binding.tvRepo.text = settings.url
        binding.tvBranch.text = getString(
            R.string.sync_branch_value, settings.branch,
            getString(if (settings.encrypted) R.string.sync_is_encrypted else R.string.sync_is_plain),
        )
        val error = settings.lastError
        binding.tvStatus.setTextColor(
            ContextCompat.getColor(this, if (error != null && !running) R.color.status_red else R.color.textSecondary)
        )
        val pending = settings.pendingDeletions
        binding.tvPending.isVisible = pending > 0 && !running
        binding.tvPending.text = resources.getQuantityString(R.plurals.sync_pending, pending, pending)
        binding.tvStatus.text = when {
            running -> getString(R.string.sync_running)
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

    /** Passphrase fields when encrypting; a warning when not. */
    private fun renderEncryption() {
        val encrypt = binding.switchEncrypt.isChecked
        binding.layoutPassphrase.isVisible = encrypt
        binding.tvPlainWarning.isVisible = !encrypt
        binding.btnConnect.icon = ContextCompat.getDrawable(this, if (encrypt) R.drawable.ic_lock else R.drawable.ic_git)
    }

    private fun connect() {
        val url = text(binding.etUrl.text).trim().removeSuffix("/")
        val branch = text(binding.etBranch.text).trim().ifEmpty { SyncSettings.DEFAULT_BRANCH }
        val username = text(binding.etUsername.text).trim()
        val token = text(binding.etToken.text).trim()
        val encrypt = binding.switchEncrypt.isChecked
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
        binding.tilPassphrase.error =
            if (encrypt && (pass?.length ?: 0) < MIN_PASSPHRASE) getString(R.string.error_passphrase_short) else null
        binding.tilPassphrase2.error =
            if (encrypt && text(pass) != text(pass2)) getString(R.string.error_passphrase_mismatch) else null
        val tils = listOf(binding.tilUrl, binding.tilBranch, binding.tilUsername, binding.tilToken, binding.tilPassphrase, binding.tilPassphrase2)
        if (tils.any { it.error != null }) return

        val chars = if (encrypt) CharArray(pass!!.length).also { pass.getChars(0, pass.length, it, 0) } else null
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

    private fun pull() = runManual({ CardSync.pull(this) }) { getString(R.string.sync_pulled, it.received) }

    private fun push() = runManual({
        CardSync.push(this) { names -> withContext(Dispatchers.Main) { allowDeletions(names) } }
    }) { getString(R.string.sync_pushed, it.sent) }

    /** Runs a manual pull or push, then says how it went. */
    private fun runManual(action: suspend () -> SyncOutcome, done: (SyncOutcome) -> String) {
        if (busy) return
        busy = true
        render()
        lifecycleScope.launch {
            try {
                val outcome = action()
                Snackbar.make(binding.root, done(outcome), Snackbar.LENGTH_LONG).show()
            } catch (e: SyncException) {
                if (e.reason == SyncException.Reason.CANCELLED) {
                    Snackbar.make(binding.root, R.string.sync_push_cancelled, Snackbar.LENGTH_LONG).show()
                } else {
                    MaterialAlertDialogBuilder(this@SyncActivity)
                        .setTitle(R.string.title_sync)
                        .setMessage(message(this@SyncActivity, e.reason, e.message))
                        .setPositiveButton(android.R.string.ok, null)
                        .show()
                }
            } finally {
                busy = false
                render()
            }
        }
    }

    /**
     * Asks before cards deleted on this phone are deleted from the repository: shows which,
     * then has the user unlock with the phone's screen lock (fingerprint, face, PIN, pattern
     * or password). A phone without a screen lock only gets the question.
     */
    private suspend fun allowDeletions(names: List<String>): Boolean {
        val agreed = suspendCancellableCoroutine { cont ->
            val dialog = MaterialAlertDialogBuilder(this)
                .setTitle(R.string.sync_confirm_title)
                .setMessage(getString(R.string.sync_confirm_body, names.joinToString("\n• ", prefix = "\n\n• ")))
                .setNegativeButton(R.string.action_cancel) { _, _ -> if (cont.isActive) cont.resume(false) }
                .setPositiveButton(R.string.action_delete_and_push) { _, _ -> if (cont.isActive) cont.resume(true) }
                .setOnCancelListener { if (cont.isActive) cont.resume(false) }
                .show()
            cont.invokeOnCancellation { dialog.dismiss() }
        }
        if (!agreed) return false
        val authenticators = BIOMETRIC_WEAK or DEVICE_CREDENTIAL
        if (BiometricManager.from(this).canAuthenticate(authenticators) != BiometricManager.BIOMETRIC_SUCCESS) {
            return true
        }
        return suspendCancellableCoroutine { cont ->
            val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    if (cont.isActive) cont.resume(true)
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (cont.isActive) cont.resume(false)
                }
                // onAuthenticationFailed: one wrong finger; the prompt stays open for another try.
            })
            prompt.authenticate(
                BiometricPrompt.PromptInfo.Builder()
                    .setTitle(getString(R.string.sync_confirm_title))
                    .setSubtitle(getString(R.string.sync_confirm_subtitle, names.size))
                    .setAllowedAuthenticators(authenticators)
                    .build()
            )
            cont.invokeOnCancellation { prompt.cancelAuthentication() }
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
            SyncException.Reason.ENCRYPTED -> context.getString(R.string.sync_error_encrypted)
            SyncException.Reason.NOT_ENCRYPTED -> context.getString(R.string.sync_error_not_encrypted)
            SyncException.Reason.CORRUPT -> context.getString(R.string.sync_error_corrupt, detail.orEmpty())
            SyncException.Reason.BUSY -> context.getString(R.string.sync_error_busy)
            SyncException.Reason.CANCELLED -> context.getString(R.string.sync_push_cancelled)
            SyncException.Reason.OTHER -> context.getString(R.string.sync_error_other, detail.orEmpty())
        }
    }
}
