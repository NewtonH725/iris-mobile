package io.github.newtonh725.irismobile.core.culling

import io.github.newtonh725.irismobile.core.io.FileRef
import io.github.newtonh725.irismobile.core.model.CullingMetadata

public sealed interface CollisionResolution {
    public data object SkipIdentical : CollisionResolution
    public data class UseTargetName(public val targetName: String) : CollisionResolution
    public data object SameDirectoryBlocked : CollisionResolution
    public data object Exhausted : CollisionResolution
}

public enum class TargetSyncState {
    NOT_COPIED,
    QUEUED,
    COPYING,
    COPIED,
    ERROR,
}

public data class TargetAssetStatus(
    public val state: TargetSyncState = TargetSyncState.NOT_COPIED,
    public val targetRefs: List<FileRef> = emptyList(),
    public val errorMessage: String? = null,
) {
    public val isBackedUp: Boolean
        get() = state == TargetSyncState.COPIED

    public val isPending: Boolean
        get() = state == TargetSyncState.QUEUED || state == TargetSyncState.COPYING
}

public sealed interface UndoAction {
    public val assetId: Long
    public val stem: String

    public data class MetadataChange(
        override val assetId: Long,
        override val stem: String,
        public val previous: CullingMetadata,
        public val updated: CullingMetadata,
    ) : UndoAction

    public data class Trashed(
        override val assetId: Long,
        override val stem: String,
        public val movedRefs: List<Pair<FileRef, FileRef>>,
        public val relativeParent: String = "",
    ) : UndoAction

    public data class CopiedToSelected(
        override val assetId: Long,
        override val stem: String,
        public val copiedRefs: List<FileRef>,
    ) : UndoAction

    public data class MovedToSelected(
        override val assetId: Long,
        override val stem: String,
        public val movedRefs: List<Pair<FileRef, FileRef>>,
        public val relativeParent: String = "",
    ) : UndoAction

    public data class DirectPickAndCopy(
        override val assetId: Long,
        override val stem: String,
        public val previousMeta: CullingMetadata,
        public val updatedMeta: CullingMetadata,
        public val copiedRefs: List<FileRef> = emptyList(),
    ) : UndoAction

    public data class RemovedFromTarget(
        override val assetId: Long,
        override val stem: String,
        public val removedRefs: List<FileRef>,
    ) : UndoAction
}
