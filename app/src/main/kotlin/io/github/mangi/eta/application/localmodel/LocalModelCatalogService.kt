package io.github.mangi.eta.application.localmodel

import android.content.Context
import android.net.Uri
import io.github.mangi.eta.EtaApp
import io.github.mangi.eta.data.repository.LocalModelRecord
import io.github.mangi.eta.data.repository.LocalModelRepository
import io.github.mangi.eta.data.repository.LocalModelRuntimeSettings
import io.github.mangi.eta.data.repository.RuntimeConfigRepository

internal object LocalModelCatalogService {
    val models = LocalModelRepository.models
    val download = LocalModelRepository.download
    val downloadStatus = LocalModelRepository.downloadStatus
    val runtime = LocalModelRepository.runtime

    fun defaultDownloadUrl(context: Context) = LocalModelRepository.defaultDownloadUrl(context)
    fun setDefaultDownloadUrl(context: Context, url: String) = LocalModelRepository.setDefaultDownloadUrl(context, url)
    fun presetFor(url: String) = LocalModelRepository.presetFor(url)
    fun presetForRecord(record: LocalModelRecord) = LocalModelRepository.presetForRecord(record)
    fun validateDownloadUrl(url: String) = LocalModelRepository.validateDownloadUrl(url)
    fun validateServiceEndpoint(endpoint: String) = LocalModelRepository.validateServiceEndpoint(endpoint)

    suspend fun refresh() = LocalModelRepository.refresh()
    suspend fun startDownload(context: Context, displayName: String, url: String) =
        LocalModelRepository.startDownload(context, displayName, url)
    fun cancelDownload(context: Context) = LocalModelRepository.cancelDownload(context)
    fun clearFinishedDownload(context: Context) = LocalModelRepository.clearFinishedDownload(context)

    suspend fun importUri(context: Context, uri: Uri) = LocalModelRepository.importUri(context, uri)
    suspend fun importMnnTreeUri(context: Context, uri: Uri) = LocalModelRepository.importMnnTreeUri(context, uri)

    suspend fun updateRuntimeSettings(recordId: String, transform: (LocalModelRuntimeSettings) -> LocalModelRuntimeSettings) {
        LocalModelRepository.updateRuntimeSettings(recordId, transform)
        RuntimeConfigRepository.syncToRemotePreferences(EtaApp.serviceInstance)
    }

    suspend fun bindToProvider(
        recordId: String,
        endpoint: String,
        serverModelId: String,
        contextWindow: Int,
        supportsTools: Boolean,
        supportsVision: Boolean,
    ) = LocalModelRepository.bindToProvider(recordId, endpoint, serverModelId, contextWindow, supportsTools, supportsVision)
}
