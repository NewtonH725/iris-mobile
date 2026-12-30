package io.github.newtonh725.irismobile.storage

import android.net.Uri
import io.github.newtonh725.irismobile.core.culling.UndoAction
import io.github.newtonh725.irismobile.core.io.FileRef
import io.github.newtonh725.irismobile.core.model.CullingMetadata
import io.github.newtonh725.irismobile.core.model.PhotoAsset
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Serialized, non-blocking background I/O queue for:
 * - Coalesced source `.xmp` writes (+ optional Target `.xmp` re-sync)
 * - Cancellable direct copies to Target (`QUEUED -> COPYING -> COPIED / ERROR`)
 * - Verified Target copy removals, Trash moves, and Undo file operations
 */
class TargetSyncQueue(
    private val executor: AndroidCullingExecutor,
) {
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val serialDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + serialDispatcher)

    private val lock = Any()
    private val pendingXmpByAssetId = LinkedHashMap<Long, XmpWriteTask>()
    private val pendingCopyQueue = ArrayDeque<CopyTask>()
    private val pendingCopyAssetIds = HashSet<Long>()
    private val activeCopyJobByAssetId = HashMap<Long, Job>()
    private val generalTasks = ArrayDeque<suspend () -> Unit>()
    private val wakeupChannel = Channel<Unit>(Channel.CONFLATED)

    private val _pendingCopyCount = MutableStateFlow(0)
    val pendingCopyCount: StateFlow<Int> = _pendingCopyCount.asStateFlow()

    private data class XmpWriteTask(
        val asset: PhotoAsset,
        val updatedMeta: CullingMetadata,
        val treeUri: Uri?,
        val posixDir: File?,
        val selectedTargetUri: String?,
        val targetRefsForSync: List<FileRef>?,
        val onSourceXmpWritten: (Long, FileRef) -> Unit,
        val onTargetXmpSynced: (Long, FileRef) -> Unit,
        val onSourceXmpFailed: (Long, String) -> Unit,
    )

    private data class CopyTask(
        val asset: PhotoAsset,
        val includeJpg: Boolean,
        val includeXmp: Boolean,
        val latestMetadata: CullingMetadata,
        val selectedTargetUri: String,
        val treeUri: Uri?,
        val posixDir: File?,
        val onCopyingStarted: (Long) -> Unit,
        val onSuccess: (Long, List<FileRef>) -> Unit,
        val onError: (Long, String) -> Unit,
    )

    init {
        scope.launch {
            while (true) {
                drainQueue()
                wakeupChannel.receive()
            }
        }
    }

    fun enqueueXmpWrite(
        asset: PhotoAsset,
        updatedMeta: CullingMetadata,
        treeUri: Uri?,
        posixDir: File?,
        selectedTargetUri: String?,
        targetRefsForSync: List<FileRef>?,
        onSourceXmpWritten: (Long, FileRef) -> Unit,
        onTargetXmpSynced: (Long, FileRef) -> Unit,
        onSourceXmpFailed: (Long, String) -> Unit = { _, _ -> },
    ) {
        synchronized(lock) {
            pendingXmpByAssetId[asset.id] = XmpWriteTask(
                asset = asset,
                updatedMeta = updatedMeta,
                treeUri = treeUri,
                posixDir = posixDir,
                selectedTargetUri = selectedTargetUri,
                targetRefsForSync = targetRefsForSync,
                onSourceXmpWritten = onSourceXmpWritten,
                onTargetXmpSynced = onTargetXmpSynced,
                onSourceXmpFailed = onSourceXmpFailed,
            )
        }
        wakeupChannel.trySend(Unit)
    }

    fun enqueueCopy(
        asset: PhotoAsset,
        includeJpg: Boolean,
        includeXmp: Boolean,
        latestMetadata: CullingMetadata,
        selectedTargetUri: String,
        treeUri: Uri?,
        posixDir: File?,
        onCopyingStarted: (Long) -> Unit,
        onSuccess: (Long, List<FileRef>) -> Unit,
        onError: (Long, String) -> Unit,
    ) {
        synchronized(lock) {
            if (asset.id in pendingCopyAssetIds || asset.id in activeCopyJobByAssetId) {
                return
            }
            pendingCopyAssetIds.add(asset.id)
            pendingCopyQueue.addLast(
                CopyTask(
                    asset = asset,
                    includeJpg = includeJpg,
                    includeXmp = includeXmp,
                    latestMetadata = latestMetadata,
                    selectedTargetUri = selectedTargetUri,
                    treeUri = treeUri,
                    posixDir = posixDir,
                    onCopyingStarted = onCopyingStarted,
                    onSuccess = onSuccess,
                    onError = onError,
                ),
            )
            updatePendingCountLocked()
        }
        wakeupChannel.trySend(Unit)
    }

    fun cancelPendingOrRunningCopy(assetId: Long): Boolean {
        var cancelled = false
        synchronized(lock) {
            if (pendingCopyAssetIds.remove(assetId)) {
                pendingCopyQueue.removeAll { it.asset.id == assetId }
                cancelled = true
            }
            activeCopyJobByAssetId.remove(assetId)?.let { job ->
                job.cancel()
                cancelled = true
            }
            updatePendingCountLocked()
        }
        return cancelled
    }

    fun enqueueRemoveFromTarget(
        targetRefs: List<FileRef>,
        onComplete: (Result<Int>) -> Unit,
    ) {
        synchronized(lock) {
            generalTasks.addLast {
                val res = executor.removeTargetRefsVerified(targetRefs)
                onComplete(res)
            }
        }
        wakeupChannel.trySend(Unit)
    }

    fun enqueueTrash(
        asset: PhotoAsset,
        treeUri: Uri?,
        posixDir: File?,
        onComplete: (Result<UndoAction.Trashed>) -> Unit,
    ) {
        cancelPendingOrRunningCopy(asset.id)
        synchronized(lock) {
            pendingXmpByAssetId.remove(asset.id)
            generalTasks.addLast {
                val res = executor.trashAsset(asset, treeUri, posixDir)
                onComplete(res)
            }
        }
        wakeupChannel.trySend(Unit)
    }

    fun enqueueUndoFileOperation(
        action: UndoAction,
        treeUri: Uri?,
        posixDir: File?,
        onComplete: (Result<Unit>) -> Unit,
    ) {
        synchronized(lock) {
            generalTasks.addLast {
                val res = executor.undoFileOperation(action, treeUri, posixDir)
                onComplete(res)
            }
        }
        wakeupChannel.trySend(Unit)
    }

    fun clearAllPending() {
        synchronized(lock) {
            pendingXmpByAssetId.clear()
            pendingCopyQueue.clear()
            pendingCopyAssetIds.clear()
            activeCopyJobByAssetId.values.forEach { it.cancel() }
            activeCopyJobByAssetId.clear()
            generalTasks.clear()
            updatePendingCountLocked()
        }
    }

    fun dispose() {
        clearAllPending()
        scope.cancel()
    }

    private suspend fun drainQueue() {
        while (true) {
            val general = synchronized(lock) { generalTasks.removeFirstOrNull() }
            if (general != null) {
                runCatching { general() }
                continue
            }

            val xmpTask = synchronized(lock) {
                val firstKey = pendingXmpByAssetId.keys.firstOrNull() ?: return@synchronized null
                pendingXmpByAssetId.remove(firstKey)
            }
            if (xmpTask != null) {
                runCatching {
                    val savedRef = executor.writeXmpAtomic(
                        asset = xmpTask.asset,
                        updated = xmpTask.updatedMeta,
                        treeUri = xmpTask.treeUri,
                        posixDir = xmpTask.posixDir,
                    )
                    if (savedRef != null) {
                        xmpTask.onSourceXmpWritten(xmpTask.asset.id, savedRef)
                    } else {
                        xmpTask.onSourceXmpFailed(
                            xmpTask.asset.id,
                            "Impossibile scrivere il sidecar .xmp per ${xmpTask.asset.stem}",
                        )
                    }
                    val targetRefs = xmpTask.targetRefsForSync
                    if (!targetRefs.isNullOrEmpty() && !xmpTask.selectedTargetUri.isNullOrBlank()) {
                        val syncedRef = executor.syncXmpInTarget(
                            asset = xmpTask.asset,
                            updatedMeta = xmpTask.updatedMeta,
                            currentTargetRefs = targetRefs,
                            selectedTargetUri = xmpTask.selectedTargetUri,
                            treeUri = xmpTask.treeUri,
                            posixDir = xmpTask.posixDir,
                        )
                        if (syncedRef != null) {
                            xmpTask.onTargetXmpSynced(xmpTask.asset.id, syncedRef)
                        }
                    }
                }.onFailure { err ->
                    xmpTask.onSourceXmpFailed(
                        xmpTask.asset.id,
                        err.message ?: "Errore scrittura .xmp per ${xmpTask.asset.stem}",
                    )
                }
                continue
            }

            val copyTask = synchronized(lock) {
                val next = pendingCopyQueue.removeFirstOrNull() ?: return@synchronized null
                pendingCopyAssetIds.remove(next.asset.id)
                next
            }
            if (copyTask != null) {
                executeCopyTask(copyTask)
                continue
            }

            break
        }
    }

    private suspend fun executeCopyTask(task: CopyTask) {
        val copyJob = Job()
        synchronized(lock) {
            activeCopyJobByAssetId[task.asset.id] = copyJob
            updatePendingCountLocked()
        }
        task.onCopyingStarted(task.asset.id)

        try {
            val result = executor.copySingleAssetToTargetVerified(
                asset = task.asset,
                includeJpg = task.includeJpg,
                includeXmp = task.includeXmp,
                latestMetadata = task.latestMetadata,
                selectedTargetUri = task.selectedTargetUri,
                treeUri = task.treeUri,
                posixDir = task.posixDir,
                checkCancelled = { copyJob.ensureActive() },
            )
            if (copyJob.isCancelled) {
                result.getOrNull()?.let { created ->
                    if (created.isNotEmpty()) {
                        runCatching { executor.removeTargetRefsVerified(created) }
                    }
                }
                return
            }
            result.fold(
                onSuccess = { refs -> task.onSuccess(task.asset.id, refs) },
                onFailure = { err ->
                    if (err is CancellationException || copyJob.isCancelled) return
                    task.onError(task.asset.id, err.message ?: "Errore copia in Target")
                },
            )
        } catch (_: CancellationException) {
            // Cancelled cleanly by user (unpick / cancel)
        } catch (t: Throwable) {
            if (!copyJob.isCancelled) {
                task.onError(task.asset.id, t.message ?: "Errore copia in Target")
            }
        } finally {
            synchronized(lock) {
                activeCopyJobByAssetId.remove(task.asset.id)
                updatePendingCountLocked()
            }
        }
    }

    private fun updatePendingCountLocked() {
        _pendingCopyCount.value = pendingCopyQueue.size + activeCopyJobByAssetId.size
    }
}
