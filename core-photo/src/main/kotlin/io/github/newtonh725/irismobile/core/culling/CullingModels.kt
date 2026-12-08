package io.github.newtonh725.irismobile.core.culling

import io.github.newtonh725.irismobile.core.io.FileRef
import io.github.newtonh725.irismobile.core.model.CullingMetadata

public sealed interface CollisionResolution {
    public data object SkipIdentical : CollisionResolution
    public data class UseTargetName(public val targetName: String) : CollisionResolution
    public data object SameDirectoryBlocked : CollisionResolution
    public data object Exhausted : CollisionResolution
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
    ) : UndoAction
}
