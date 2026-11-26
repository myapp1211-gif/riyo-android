package com.riyo.app.ui

import com.riyo.app.AppContainer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch

/**
 * Every screen flow that reads storage ends with this, before any stand-in catch and before stateIn (ScreenFlowsGuardTest). A
 * storage failure becomes the explicit storage-read state, which the app shows in place of every screen; the flow then stops and
 * emits no stand-in. Anything that is not a storage failure is rethrown unchanged (STORAGE_ERROR_HANDLING_CHECK section 4.1).
 */
fun <T> Flow<T>.storageRead(c: AppContainer, where: String): Flow<T> = catch { e -> if (!c.reads.record(where, e)) throw e }

/**
 * S4 (owner, 26 Nov 2026): in place of a stand-in that would read as calm or zero (no hold-back, nothing waiting, no suggestion),
 * any fault but cancellation is the same explicit state. An Error is rethrown.
 */
fun <T> Flow<T>.faultIsExplicit(c: AppContainer, where: String): Flow<T> = catch { e -> if (!c.reads.recordAny(where, e)) throw e }
