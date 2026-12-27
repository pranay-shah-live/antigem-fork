package ai.antigem.domain.chat

import ai.antigem.data.files.AttachedFiles
import ai.antigem.data.files.FileKinds
import ai.antigem.data.media.InlineMediaStore
import ai.antigem.data.remote.services.AgyModelService
import ai.antigem.domain.model.ChatAttachment

/** Bind trajectory processing to the current bridge and the app's live model registry. */
class TrajectoryEngine(toolPreviews: Boolean = false) : TrajectoryProcessor(toolPreviews, InlineMediaStore) {
    override fun resolveCloudModel(name: String) = AgyModelService.modelEnumForCloudName(name)
    override fun formatSize(bytes: Long) = FileKinds.formatSize(bytes)
    override fun attachedFiles(text: String, idPrefix: String) = extractAttachedFiles(text, idPrefix)
    override fun visiblePrompt(text: String) = ai.antigem.data.agent.PromptText.cleanTitle(text).trim()
}

internal fun extractAttachedFiles(text: String, idPrefix: String): List<ChatAttachment> =
    AttachedFiles.extract(text, idPrefix).second
