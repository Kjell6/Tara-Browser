package de.kjell.zencompanion.ui.desktopsync

import android.content.Context
import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.kjell.zencompanion.data.AccountStore
import de.kjell.zencompanion.sync.DesktopBrowser
import de.kjell.zencompanion.sync.FxACrypto
import de.kjell.zencompanion.sync.ardia.ArdiaAccount
import de.kjell.zencompanion.sync.ardia.ArdiaEngine
import de.kjell.zencompanion.sync.ardia.ArdiaPhrase
import de.kjell.zencompanion.sync.ardia.ArdiaPhraseException
import de.kjell.zencompanion.sync.ardia.ArdiaSync
import de.kjell.zencompanion.sync.ardia.ArdiaSyncException
import de.kjell.zencompanion.sync.ardia.ArdiaView
import de.kjell.zencompanion.sync.ardia.DocumentDirectory
import de.kjell.zencompanion.util.FriendlyError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/** What connecting to Ardia needs from the engine and the system, replaceable in tests. */
interface ArdiaJoining {
    /** Keeps access to a folder the reader chose. */
    fun keepAccess(folder: String): Boolean
    fun giveBackAccess(folder: String)
    suspend fun folderName(folder: String): String?
    suspend fun join(account: ArdiaAccount, folder: String): ArdiaEngine.Outcome
    suspend fun sync(account: ArdiaAccount): ArdiaEngine.Outcome

    /** Undoes a join that did not become a sign-in. */
    suspend fun abandon(account: ArdiaAccount)
}

class LiveArdiaJoining(private val context: Context) : ArdiaJoining {
    override fun keepAccess(folder: String) = ArdiaSync.keepAccess(context, Uri.parse(folder))

    override fun giveBackAccess(folder: String) = ArdiaSync.giveBackAccess(context, Uri.parse(folder))

    override suspend fun folderName(folder: String): String? =
        withContext(kotlinx.coroutines.Dispatchers.IO) { DocumentDirectory.displayName(context, Uri.parse(folder)) }

    override suspend fun join(account: ArdiaAccount, folder: String) =
        ArdiaSync.engine(context).join(account, folder, ArdiaSync.deviceName)

    // Not listed on the desktop before the sign-in is finished.
    override suspend fun sync(account: ArdiaAccount) =
        ArdiaSync.engine(context).sync(account, ArdiaSync.deviceName, announces = false)

    override suspend fun abandon(account: ArdiaAccount) = ArdiaSync.engine(context).abandon(account)
}

/** What was wrong with the typed words. */
sealed interface ArdiaPhraseProblem {
    data class WordCount(val count: Int) : ArdiaPhraseProblem
    data class UnknownWord(val word: String, val position: Int) : ArdiaPhraseProblem
    data object Checksum : ArdiaPhraseProblem
}

/**
 * Connects this phone to an Ardia sync: the folder from the system's picker and
 * the 24 words. Nothing is kept until both belong together and the first
 * profile has arrived. Port of `ArdiaSetupModel.swift`.
 *
 * The words are never written to saved state; a restarted app asks for them
 * again.
 */
class ArdiaSetupViewModel(
    private val joining: ArdiaJoining,
    /** How often an empty first read is tried again while files arrive. */
    private val mostTries: Int = 20,
    private val pause: suspend () -> Unit = { delay(2_000) },
) : ViewModel() {
    data class State(
        val phrase: String = "",
        val folder: String? = null,
        val folderName: String? = null,
        val isConnecting: Boolean = false,
        /** About the words, shown under them. */
        val phraseProblem: ArdiaPhraseProblem? = null,
        /** About the folder or the sync itself. */
        @param:StringRes val errorRes: Int? = null,
    ) {
        val wordCount: Int get() = ArdiaPhrase.typedWords(phrase).size
        val canConnect: Boolean get() = folder != null && wordCount > 0 && !isConnecting
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    private var connecting: Job? = null

    fun setPhrase(phrase: String) = _state.update { it.copy(phrase = phrase, phraseProblem = null) }

    fun picked(folder: String) {
        val previous = _state.value.folder
        if (!joining.keepAccess(folder)) {
            _state.update { it.copy(errorRes = FriendlyError.messageRes(ArdiaSyncException.FolderUnavailable())) }
            return
        }
        if (previous != null && previous != folder) joining.giveBackAccess(previous)
        _state.update { it.copy(folder = folder, folderName = null, errorRes = null) }
        viewModelScope.launch {
            val name = joining.folderName(folder)
            _state.update { if (it.folder == folder) it.copy(folderName = name) else it }
        }
    }

    /** [onConnected] stores the account; it throws when that fails. */
    fun connect(onConnected: (AccountStore.AccountSnapshot) -> Unit) {
        val folder = _state.value.folder ?: return
        if (_state.value.isConnecting) return
        val entropy = try {
            ArdiaPhrase.entropy(_state.value.phrase)
        } catch (error: ArdiaPhraseException) {
            _state.update { it.copy(phraseProblem = problem(error), errorRes = null) }
            return
        }
        _state.update { it.copy(isConnecting = true, phraseProblem = null, errorRes = null) }
        connecting = viewModelScope.launch {
            val account = ArdiaAccount(UUID.randomUUID().toString(), entropy)
            try {
                join(account, folder)
                onConnected(
                    AccountStore.AccountSnapshot(
                        email = "",
                        uid = account.uid,
                        sessionTokenHex = "",
                        kBHex = "",
                        browser = DesktopBrowser.ARDIA,
                        ardiaEntropyHex = FxACrypto.hex(entropy),
                    ),
                )
                // The folder belongs to the sign-in now, the words to nobody here.
                _state.value = State()
            } catch (error: Exception) {
                withContext(NonCancellable) { joining.abandon(account) }
                val message = if (error is CancellationException) null else FriendlyError.messageRes(error)
                _state.update { it.copy(isConnecting = false, errorRes = message) }
                if (error is CancellationException) throw error
            }
        }
    }

    private suspend fun join(account: ArdiaAccount, folder: String) {
        var outcome = joining.join(account, folder)
        var tries = 0
        // The app that copies the folder hands the files over one by one.
        while (ArdiaView(outcome.replica).profiles.isEmpty()) {
            tries++
            if (tries > mostTries) throw ArdiaSyncException.StillDownloading()
            pause()
            outcome = joining.sync(account)
        }
    }

    fun cancel() {
        connecting?.cancel()
    }

    /** The sheet is gone: nothing typed or chosen stays behind. */
    fun close() {
        cancel()
        _state.value.folder?.let(joining::giveBackAccess)
        _state.value = State()
    }

    private fun problem(error: ArdiaPhraseException): ArdiaPhraseProblem = when (error) {
        is ArdiaPhraseException.WordCount -> ArdiaPhraseProblem.WordCount(error.count)
        is ArdiaPhraseException.UnknownWord -> ArdiaPhraseProblem.UnknownWord(error.word, error.position)
        is ArdiaPhraseException.Checksum -> ArdiaPhraseProblem.Checksum
    }
}
