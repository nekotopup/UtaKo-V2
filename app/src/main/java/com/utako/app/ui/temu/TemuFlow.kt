package com.utako.app.ui.temu

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.utako.app.AppContainer
import com.utako.app.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Route constants kept from Auvalys' TemuFeature; the host screen owns the list/page switch. */
object TemuFeature {
    const val LIST = "temu"
    const val PAGE = "temu.page"
    const val ARG_ID = "id"
    const val ARG_INVITE = "invite"
    const val ARG_JOIN = "join"
}

/**
 * Creating and joining: the list screen is open only with a signed-in UtaKo account. Joining resolves the code (or
 * invite link) and shows the confirm sheet; nothing changes before the user taps "Gabung". After creating or joining
 * the taste is uploaded at once (up to 20 s) and the page opens.
 */
class TemuFlow(
    private val app: AppContainer,
    private val context: Context,
    private val scope: CoroutineScope,
    private val openPage: (id: String, invite: Boolean) -> Unit,
    private val openList: () -> Unit = {},
) {
    sealed interface Next {
        data object Create : Next
        class Join(val code: String) : Next
    }

    sealed interface Step {
        data object None : Step
        data object Code : Step
        class Confirm(val code: String, val invite: TemuInvite) : Step
    }

    var step by mutableStateOf<Step>(Step.None)
        private set

    var busy by mutableStateOf(false)
        private set

    /** What went wrong with the typed code, under the code field ("Kode tidak ditemukan"). */
    var codeError by mutableStateOf<String?>(null)

    fun create() = start(Next.Create)

    /** "Gabung dengan kode": the code sheet. */
    fun askCode() {
        if (!busy) step = Step.Code
    }

    /** A code from a link: a Titik Temu invite. */
    fun join(code: String) = start(Next.Join(code))

    /** A code typed, pasted or scanned: an invite link or the bare code. */
    fun submitCode(typed: String) {
        if (busy) return
        codeError = null
        val code = TemuCodes.parse(typed)
        if (code == null) {
            codeError = context.getString(R.string.temu_code_invalid)
            return
        }
        busy = true
        scope.launch {
            try {
                joinNow(code, null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: TemuException) {
                if (e.problem == TemuProblem.UNAUTHORIZED) step = Step.None
                else codeError = context.getString(TemuMessages.of(e.problem, TemuPlace.CODE))
            } catch (e: Exception) {
                android.util.Log.w("AuvalysTemu", "code failed: ${e.javaClass.simpleName}")
                codeError = context.getString(R.string.social_err_later)
            } finally {
                busy = false
            }
        }
    }

    /** A sheet was closed (it animates out by itself, so it always goes); work already running still finishes. */
    fun dismiss() {
        step = Step.None
        codeError = null
    }

    private fun start(next: Next) {
        if (busy) return
        proceed(next)
    }

    /** "Gabung" on the confirm sheet. */
    fun confirm() {
        val s = step as? Step.Confirm ?: return
        work(onFail = { p -> TemuMessages.of(p, TemuPlace.CODE) }) {
            val info = TemuRepo.join(app, s.code)
            uploadNow()
            step = Step.None
            openPage(info.id, false)
        }
    }

    private fun proceed(next: Next) {
        work(onFail = { p -> TemuMessages.of(p, if (next is Next.Join) TemuPlace.CODE else TemuPlace.OTHER) }) { proceedNow(next) }
    }

    private suspend fun proceedNow(next: Next) {
        when (next) {
            Next.Create -> {
                val info = TemuRepo.create(app)
                uploadNow()
                step = Step.None
                openPage(info.id, true)
            }
            is Next.Join -> joinNow(next.code, null)
        }
    }

    /** The invite of [code] ([known] = looked up already): its join question, or its page for a member. */
    private suspend fun joinNow(code: String, known: TemuInvite?) {
        val invite = known ?: TemuRepo.invite(app, code)
        TemuRepo.loadCache(app)
        val member = TemuRepo.list.value.items.orEmpty().firstOrNull { it.id == invite.temuId || it.code == code }
        if (member != null) {
            step = Step.None
            openPage(member.id, false)
        } else {
            step = Step.Confirm(code, invite)
        }
    }

    /** The taste right after creating or joining; it finishes in the background even when the page changes. */
    private suspend fun uploadNow() {
        withTimeoutOrNull(20_000L) {
            withContext(Dispatchers.IO) { runCatching { TasteSync.run(app, TemuUploadRules.Reason.JOINED) }.getOrDefault(false) }
        }
    }

    private fun work(onFail: (TemuProblem) -> Int, block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: TemuException) {
                if (e.problem != TemuProblem.UNAUTHORIZED) Toasts.show(context.getString(onFail(e.problem)), failure = true)
                if (e.problem == TemuProblem.UNAUTHORIZED) step = Step.None
            } catch (e: Exception) {
                android.util.Log.w("AuvalysTemu", "flow failed: ${e.javaClass.simpleName}")
                Toasts.show(context.getString(R.string.social_err_later), failure = true)
            } finally {
                busy = false
            }
        }
    }
}
