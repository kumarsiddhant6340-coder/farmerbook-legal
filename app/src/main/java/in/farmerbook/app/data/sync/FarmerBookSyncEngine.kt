package `in`.farmerbook.app.data.sync

import `in`.farmerbook.app.data.google.GoogleSheetWriter
import `in`.farmerbook.app.data.google.LiveStateOutcome
import `in`.farmerbook.app.data.google.PhotoUploadOutcome
import `in`.farmerbook.app.data.google.SheetWriteOutcome
import `in`.farmerbook.app.data.local.BiltiEntityMapper
import `in`.farmerbook.app.data.local.EntityTypes
import `in`.farmerbook.app.data.local.FarmerBookDao
import `in`.farmerbook.app.data.local.Phase5EntityMapper
import `in`.farmerbook.app.data.local.PhotoStatuses
import `in`.farmerbook.app.data.local.PhotoTypes
import `in`.farmerbook.app.data.local.QueueOperations
import `in`.farmerbook.app.data.local.SyncStatuses
import `in`.farmerbook.app.domain.KharchaEntry
import `in`.farmerbook.app.domain.SheetRowWriter
import `in`.farmerbook.app.domain.StockEntry
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.time.Instant

sealed class SyncRunResult {
    data class Completed(
        val syncedBiltis: Int,
        val uploadedPhotos: Int,
        val conflicts: Int,
        val failed: Int,
    ) : SyncRunResult()
    data object TokenExpired : SyncRunResult()
    data object NoSession : SyncRunResult()
    data object AlreadyRunning : SyncRunResult()
    data object MissingOrRevoked : SyncRunResult()
}

/**
 * Offline-first idempotent sync engine for Phase 4 & Phase 5 (Bilti, Kharcha, Stock).
 * - Strictly checks live IDs and `Rev` before every Sheet write (zero duplicate rows, zero silent overwrites).
 * - Writes each record + Badlav Log + new Suchi inside ONE single atomic `batchUpdate`.
 * - NEVER writes virtual `[stock se]` Kharcha rows into Google Sheets.
 * - Uploads Bilti and Bill photos separately so photo failure NEVER blocks or rolls back saves.
 */
class FarmerBookSyncEngine(
    private val dao: FarmerBookDao,
    private val writer: GoogleSheetWriter = GoogleSheetWriter(),
) {
    private val mutex = Mutex()

    suspend fun runDataSync(
        ownerSub: String,
        accessToken: String,
        spreadsheetId: String,
    ): SyncRunResult {
        if (ownerSub.isBlank() || accessToken.isBlank() || spreadsheetId.isBlank()) {
            return SyncRunResult.NoSession
        }
        if (!mutex.tryLock()) return SyncRunResult.AlreadyRunning

        var syncedCount = 0
        var conflictCount = 0
        var failedCount = 0

        try {
            val items = dao.getRunnableSyncItems(ownerSub)
            if (items.isEmpty()) {
                return SyncRunResult.Completed(0, 0, 0, 0)
            }

            for (item in items) {
                val liveState = when (val liveRes = writer.fetchLiveState(accessToken, spreadsheetId)) {
                    is LiveStateOutcome.Success -> liveRes.state
                    LiveStateOutcome.TokenExpired -> return SyncRunResult.TokenExpired
                    LiveStateOutcome.PermissionDenied,
                    LiveStateOutcome.MissingOrDeleted,
                    -> return SyncRunResult.MissingOrRevoked
                    is LiveStateOutcome.NetworkError -> {
                        markItemFailed(ownerSub, item, liveRes.reason)
                        failedCount++
                        continue
                    }
                }

                when (item.entityType) {
                    EntityTypes.KHARCHA -> {
                        val outcome = syncKharchaItem(ownerSub, accessToken, spreadsheetId, item, liveState)
                        when (outcome) {
                            ItemSyncOutcome.Synced -> syncedCount++
                            ItemSyncOutcome.Conflict -> conflictCount++
                            ItemSyncOutcome.Failed -> failedCount++
                            ItemSyncOutcome.TokenExpired -> return SyncRunResult.TokenExpired
                            ItemSyncOutcome.MissingOrRevoked -> return SyncRunResult.MissingOrRevoked
                        }
                    }
                    EntityTypes.STOCK -> {
                        val outcome = syncStockItem(ownerSub, accessToken, spreadsheetId, item, liveState)
                        when (outcome) {
                            ItemSyncOutcome.Synced -> syncedCount++
                            ItemSyncOutcome.Conflict -> conflictCount++
                            ItemSyncOutcome.Failed -> failedCount++
                            ItemSyncOutcome.TokenExpired -> return SyncRunResult.TokenExpired
                            ItemSyncOutcome.MissingOrRevoked -> return SyncRunResult.MissingOrRevoked
                        }
                    }
                    else -> {
                        val outcome = syncBiltiItem(ownerSub, accessToken, spreadsheetId, item, liveState)
                        when (outcome) {
                            ItemSyncOutcome.Synced -> syncedCount++
                            ItemSyncOutcome.Conflict -> conflictCount++
                            ItemSyncOutcome.Failed -> failedCount++
                            ItemSyncOutcome.TokenExpired -> return SyncRunResult.TokenExpired
                            ItemSyncOutcome.MissingOrRevoked -> return SyncRunResult.MissingOrRevoked
                        }
                    }
                }
            }

            return SyncRunResult.Completed(syncedCount, 0, conflictCount, failedCount)
        } finally {
            mutex.unlock()
        }
    }

    private enum class ItemSyncOutcome { Synced, Conflict, Failed, TokenExpired, MissingOrRevoked }

    private suspend fun syncBiltiItem(
        ownerSub: String,
        accessToken: String,
        spreadsheetId: String,
        item: `in`.farmerbook.app.data.local.SyncQueueEntity,
        liveState: `in`.farmerbook.app.data.google.LiveSpreadsheetState,
    ): ItemSyncOutcome {
        val bilti = BiltiEntityMapper.biltiFromJson(item.payloadJson)
        if (bilti == null) {
            dao.deleteSyncItem(ownerSub, item.queueId)
            return ItemSyncOutcome.Synced
        }
        val isCreate = item.operation == QueueOperations.CREATE
        val existingRow = liveState.biltiTab.rowsById[item.entityId]

        if (!isCreate && existingRow != null && SheetRowWriter.detectConflict(existingRow.rev, item.baseRev)) {
            val remoteBilti = liveState.parsed.biltis.firstOrNull { it.biltiId == item.entityId }
            val remoteJson = remoteBilti?.let { BiltiEntityMapper.biltiToJson(it) }.orEmpty()
            dao.upsertSyncItem(
                item.copy(
                    status = SyncStatuses.CONFLICT,
                    remoteRev = existingRow.rev,
                    remoteSnapshotJson = remoteJson,
                    lastError = "REV_MISMATCH",
                )
            )
            dao.updateBiltiSyncStatus(ownerSub, item.entityId, SyncStatuses.CONFLICT)
            return ItemSyncOutcome.Conflict
        }

        val oldBilti = item.oldSnapshotJson.takeIf { it.isNotBlank() }?.let { BiltiEntityMapper.biltiFromJson(it) }
        val newSuchi = BiltiEntityMapper.suchiListFromJson(item.newSuchiJson)
        val batchJson = SheetRowWriter.buildAtomicBiltiBatchUpdateJson(
            bilti = bilti,
            targetRev = item.targetRev,
            isCreate = isCreate,
            operationLabel = item.operation,
            oldSummaryText = oldBilti?.let { SheetRowWriter.summarizeBiltiForLog(it) }.orEmpty(),
            newSummaryText = SheetRowWriter.summarizeBiltiForLog(bilti),
            newSuchiItems = newSuchi,
            biltiTab = liveState.biltiTab,
            lineTab = liveState.lineTab,
            badlavTab = liveState.badlavTab,
            suchiTab = liveState.suchiTab,
            existingSuchiKeys = liveState.existingSuchiKeys,
            nowIso = Instant.now().toString(),
        )

        if (batchJson == null) {
            markBiltiSynced(ownerSub, item.queueId, bilti, existingRow?.rev ?: item.targetRev)
            return ItemSyncOutcome.Synced
        }

        return when (val writeRes = writer.executeBatchUpdate(accessToken, spreadsheetId, batchJson)) {
            SheetWriteOutcome.Success -> {
                markBiltiSynced(ownerSub, item.queueId, bilti, item.targetRev)
                ItemSyncOutcome.Synced
            }
            SheetWriteOutcome.TokenExpired -> ItemSyncOutcome.TokenExpired
            SheetWriteOutcome.PermissionDenied,
            SheetWriteOutcome.MissingOrDeleted,
            -> ItemSyncOutcome.MissingOrRevoked
            is SheetWriteOutcome.NetworkError -> {
                markItemFailed(ownerSub, item, writeRes.reason)
                ItemSyncOutcome.Failed
            }
        }
    }

    private suspend fun syncKharchaItem(
        ownerSub: String,
        accessToken: String,
        spreadsheetId: String,
        item: `in`.farmerbook.app.data.local.SyncQueueEntity,
        liveState: `in`.farmerbook.app.data.google.LiveSpreadsheetState,
    ): ItemSyncOutcome {
        val entry = Phase5EntityMapper.kharchaFromJson(item.payloadJson)
        if (entry == null || entry.isFromStock) {
            // Never write virtual "[stock se]" entries to Google Sheet Kharcha tab!
            dao.deleteSyncItem(ownerSub, item.queueId)
            return ItemSyncOutcome.Synced
        }
        val kharchaTab = liveState.kharchaTab ?: run {
            markItemFailed(ownerSub, item, "MISSING_KHARCHA_TAB")
            return ItemSyncOutcome.Failed
        }
        val isCreate = item.operation == QueueOperations.CREATE
        val existingRow = kharchaTab.rowsById[item.entityId]

        if (!isCreate && existingRow != null && SheetRowWriter.detectConflict(existingRow.rev, item.baseRev)) {
            val remoteEntry = liveState.parsed.kharchas.firstOrNull { it.id == item.entityId }
            val remoteJson = remoteEntry?.let { Phase5EntityMapper.kharchaToJson(it) }.orEmpty()
            dao.upsertSyncItem(
                item.copy(
                    status = SyncStatuses.CONFLICT,
                    remoteRev = existingRow.rev,
                    remoteSnapshotJson = remoteJson,
                    lastError = "REV_MISMATCH",
                )
            )
            dao.updateKharchaSyncStatus(ownerSub, item.entityId, SyncStatuses.CONFLICT)
            return ItemSyncOutcome.Conflict
        }

        val oldEntry = item.oldSnapshotJson.takeIf { it.isNotBlank() }?.let { Phase5EntityMapper.kharchaFromJson(it) }
        val newSuchi = BiltiEntityMapper.suchiListFromJson(item.newSuchiJson)
        val batchJson = SheetRowWriter.buildAtomicKharchaBatchUpdateJson(
            entry = entry,
            targetRev = item.targetRev,
            isCreate = isCreate,
            operationLabel = item.operation,
            oldSummaryText = oldEntry?.let { SheetRowWriter.summarizeKharchaForLog(it) }.orEmpty(),
            newSummaryText = SheetRowWriter.summarizeKharchaForLog(entry),
            newSuchiItems = newSuchi,
            kharchaTab = kharchaTab,
            badlavTab = liveState.badlavTab,
            suchiTab = liveState.suchiTab,
            existingSuchiKeys = liveState.existingSuchiKeys,
            nowIso = Instant.now().toString(),
        )

        if (batchJson == null) {
            markKharchaSynced(ownerSub, item.queueId, entry, existingRow?.rev ?: item.targetRev)
            return ItemSyncOutcome.Synced
        }

        return when (val writeRes = writer.executeBatchUpdate(accessToken, spreadsheetId, batchJson)) {
            SheetWriteOutcome.Success -> {
                markKharchaSynced(ownerSub, item.queueId, entry, item.targetRev)
                ItemSyncOutcome.Synced
            }
            SheetWriteOutcome.TokenExpired -> ItemSyncOutcome.TokenExpired
            SheetWriteOutcome.PermissionDenied,
            SheetWriteOutcome.MissingOrDeleted,
            -> ItemSyncOutcome.MissingOrRevoked
            is SheetWriteOutcome.NetworkError -> {
                markItemFailed(ownerSub, item, writeRes.reason)
                ItemSyncOutcome.Failed
            }
        }
    }

    private suspend fun syncStockItem(
        ownerSub: String,
        accessToken: String,
        spreadsheetId: String,
        item: `in`.farmerbook.app.data.local.SyncQueueEntity,
        liveState: `in`.farmerbook.app.data.google.LiveSpreadsheetState,
    ): ItemSyncOutcome {
        val entry = Phase5EntityMapper.stockFromJson(item.payloadJson)
        if (entry == null) {
            dao.deleteSyncItem(ownerSub, item.queueId)
            return ItemSyncOutcome.Synced
        }
        val stockTab = liveState.stockTab ?: run {
            markItemFailed(ownerSub, item, "MISSING_STOCK_TAB")
            return ItemSyncOutcome.Failed
        }
        val isCreate = item.operation == QueueOperations.CREATE
        val existingRow = stockTab.rowsById[item.entityId]

        if (!isCreate && existingRow != null && SheetRowWriter.detectConflict(existingRow.rev, item.baseRev)) {
            val remoteEntry = liveState.parsed.stocks.firstOrNull { it.id == item.entityId }
            val remoteJson = remoteEntry?.let { Phase5EntityMapper.stockToJson(it) }.orEmpty()
            dao.upsertSyncItem(
                item.copy(
                    status = SyncStatuses.CONFLICT,
                    remoteRev = existingRow.rev,
                    remoteSnapshotJson = remoteJson,
                    lastError = "REV_MISMATCH",
                )
            )
            dao.updateStockSyncStatus(ownerSub, item.entityId, SyncStatuses.CONFLICT)
            return ItemSyncOutcome.Conflict
        }

        val oldEntry = item.oldSnapshotJson.takeIf { it.isNotBlank() }?.let { Phase5EntityMapper.stockFromJson(it) }
        val newSuchi = BiltiEntityMapper.suchiListFromJson(item.newSuchiJson)
        val batchJson = SheetRowWriter.buildAtomicStockBatchUpdateJson(
            entry = entry,
            targetRev = item.targetRev,
            isCreate = isCreate,
            operationLabel = item.operation,
            oldSummaryText = oldEntry?.let { SheetRowWriter.summarizeStockForLog(it) }.orEmpty(),
            newSummaryText = SheetRowWriter.summarizeStockForLog(entry),
            newSuchiItems = newSuchi,
            stockTab = stockTab,
            badlavTab = liveState.badlavTab,
            suchiTab = liveState.suchiTab,
            existingSuchiKeys = liveState.existingSuchiKeys,
            nowIso = Instant.now().toString(),
        )

        if (batchJson == null) {
            markStockSynced(ownerSub, item.queueId, entry, existingRow?.rev ?: item.targetRev)
            return ItemSyncOutcome.Synced
        }

        return when (val writeRes = writer.executeBatchUpdate(accessToken, spreadsheetId, batchJson)) {
            SheetWriteOutcome.Success -> {
                markStockSynced(ownerSub, item.queueId, entry, item.targetRev)
                ItemSyncOutcome.Synced
            }
            SheetWriteOutcome.TokenExpired -> ItemSyncOutcome.TokenExpired
            SheetWriteOutcome.PermissionDenied,
            SheetWriteOutcome.MissingOrDeleted,
            -> ItemSyncOutcome.MissingOrRevoked
            is SheetWriteOutcome.NetworkError -> {
                markItemFailed(ownerSub, item, writeRes.reason)
                ItemSyncOutcome.Failed
            }
        }
    }

    suspend fun runPhotoSync(
        ownerSub: String,
        accessToken: String,
        spreadsheetId: String,
        biltiFolderId: String,
        billFolderId: String = "",
    ): SyncRunResult {
        if (ownerSub.isBlank() || accessToken.isBlank() || spreadsheetId.isBlank()) {
            return SyncRunResult.NoSession
        }
        if (!mutex.tryLock()) return SyncRunResult.AlreadyRunning

        var uploaded = 0
        var failed = 0

        try {
            val photos = dao.getRunnablePhotoItems(ownerSub)
            if (photos.isEmpty()) return SyncRunResult.Completed(0, 0, 0, 0)

            for (photo in photos) {
                val file = File(photo.localPath)
                if (!file.exists()) {
                    dao.deletePhotoItem(ownerSub, photo.photoId)
                    continue
                }
                val isBill = photo.photoType == PhotoTypes.BILL

                val uploadRes = if (isBill) {
                    writer.uploadBillPhoto(
                        accessToken = accessToken,
                        billFolderId = billFolderId,
                        kharchaId = photo.biltiId,
                        file = file,
                    )
                } else {
                    writer.uploadBiltiPhoto(
                        accessToken = accessToken,
                        biltiFolderId = biltiFolderId,
                        biltiId = photo.biltiId,
                        file = file,
                    )
                }

                val (fileId, link) = when (uploadRes) {
                    is PhotoUploadOutcome.Success -> uploadRes.fileId to uploadRes.webViewLink
                    PhotoUploadOutcome.TokenExpired -> return SyncRunResult.TokenExpired
                    PhotoUploadOutcome.PermissionDenied -> return SyncRunResult.MissingOrRevoked
                    is PhotoUploadOutcome.NetworkError -> {
                        dao.upsertPhotoItem(
                            photo.copy(
                                status = PhotoStatuses.FAILED,
                                attempts = photo.attempts + 1,
                                lastError = uploadRes.reason,
                            )
                        )
                        if (isBill) {
                            dao.updateKharchaPhotoResult(ownerSub, photo.biltiId, "", PhotoStatuses.FAILED)
                        } else {
                            dao.updateBiltiPhotoResult(ownerSub, photo.biltiId, "", PhotoStatuses.FAILED)
                        }
                        failed++
                        continue
                    }
                }

                val liveState = when (val lr = writer.fetchLiveState(accessToken, spreadsheetId)) {
                    is LiveStateOutcome.Success -> lr.state
                    LiveStateOutcome.TokenExpired -> return SyncRunResult.TokenExpired
                    LiveStateOutcome.PermissionDenied,
                    LiveStateOutcome.MissingOrDeleted,
                    -> return SyncRunResult.MissingOrRevoked
                    is LiveStateOutcome.NetworkError -> {
                        dao.upsertPhotoItem(
                            photo.copy(
                                driveFileId = fileId,
                                driveLink = link,
                                status = PhotoStatuses.FAILED,
                                attempts = photo.attempts + 1,
                                lastError = lr.reason,
                            )
                        )
                        failed++
                        continue
                    }
                }

                val linkUpdateJson = if (isBill) {
                    liveState.kharchaTab?.let {
                        SheetRowWriter.buildBillLinkUpdateJson(
                            kharchaTab = it,
                            kharchaId = photo.biltiId,
                            billUrl = link,
                        )
                    }
                } else {
                    SheetRowWriter.buildPhotoLinkUpdateJson(
                        biltiTab = liveState.biltiTab,
                        biltiId = photo.biltiId,
                        photoUrl = link,
                    )
                }

                if (linkUpdateJson != null) {
                    when (val wr = writer.executeBatchUpdate(accessToken, spreadsheetId, linkUpdateJson)) {
                        SheetWriteOutcome.Success -> {
                            if (isBill) {
                                dao.updateKharchaPhotoResult(ownerSub, photo.biltiId, link, PhotoStatuses.UPLOADED)
                            } else {
                                dao.updateBiltiPhotoResult(ownerSub, photo.biltiId, link, PhotoStatuses.UPLOADED)
                            }
                            dao.deletePhotoItem(ownerSub, photo.photoId)
                            runCatching { file.delete() }
                            uploaded++
                        }
                        SheetWriteOutcome.TokenExpired -> return SyncRunResult.TokenExpired
                        SheetWriteOutcome.PermissionDenied,
                        SheetWriteOutcome.MissingOrDeleted,
                        -> return SyncRunResult.MissingOrRevoked
                        is SheetWriteOutcome.NetworkError -> {
                            dao.upsertPhotoItem(
                                photo.copy(
                                    driveFileId = fileId,
                                    driveLink = link,
                                    status = PhotoStatuses.FAILED,
                                    attempts = photo.attempts + 1,
                                    lastError = wr.reason,
                                )
                            )
                            failed++
                        }
                    }
                } else {
                    // Row not yet in Sheet — keep pending so it links right after data sync!
                    dao.upsertPhotoItem(
                        photo.copy(
                            driveFileId = fileId,
                            driveLink = link,
                            status = PhotoStatuses.PENDING,
                        )
                    )
                }
            }
            return SyncRunResult.Completed(0, uploaded, 0, failed)
        } finally {
            mutex.unlock()
        }
    }

    private suspend fun markItemFailed(
        ownerSub: String,
        item: `in`.farmerbook.app.data.local.SyncQueueEntity,
        reason: String,
    ) {
        dao.upsertSyncItem(
            item.copy(
                status = SyncStatuses.FAILED,
                attempts = item.attempts + 1,
                lastError = reason,
            )
        )
        when (item.entityType) {
            EntityTypes.KHARCHA -> dao.updateKharchaSyncStatus(ownerSub, item.entityId, SyncStatuses.FAILED)
            EntityTypes.STOCK -> dao.updateStockSyncStatus(ownerSub, item.entityId, SyncStatuses.FAILED)
            else -> dao.updateBiltiSyncStatus(ownerSub, item.entityId, SyncStatuses.FAILED)
        }
    }

    private suspend fun markBiltiSynced(
        ownerSub: String,
        queueId: String,
        bilti: `in`.farmerbook.app.domain.Bilti,
        confirmedRev: Int,
    ) {
        val currentEntity = dao.getBilti(ownerSub, bilti.biltiId)
        val (header, lines) = BiltiEntityMapper.toEntityPair(
            ownerSub = ownerSub,
            bilti = bilti.copy(rev = confirmedRev),
            syncStatus = SyncStatuses.SYNCED,
            localPhotoPath = currentEntity?.localPhotoPath.orEmpty(),
            photoUploadStatus = currentEntity?.photoUploadStatus ?: PhotoStatuses.NONE,
        )
        dao.saveBiltiWithLines(header, lines)
        dao.deleteSyncItem(ownerSub, queueId)
    }

    private suspend fun markKharchaSynced(
        ownerSub: String,
        queueId: String,
        entry: KharchaEntry,
        confirmedRev: Int,
    ) {
        val currentEntity = dao.getKharcha(ownerSub, entry.id)
        dao.upsertKharcha(
            Phase5EntityMapper.toKharchaEntity(
                ownerSub = ownerSub,
                entry = entry.copy(rev = confirmedRev),
                syncStatus = SyncStatuses.SYNCED,
                localPhotoPath = currentEntity?.localPhotoPath.orEmpty(),
                photoUploadStatus = currentEntity?.photoUploadStatus ?: PhotoStatuses.NONE,
            )
        )
        dao.deleteSyncItem(ownerSub, queueId)
    }

    private suspend fun markStockSynced(
        ownerSub: String,
        queueId: String,
        entry: StockEntry,
        confirmedRev: Int,
    ) {
        dao.upsertStock(
            Phase5EntityMapper.toStockEntity(
                ownerSub = ownerSub,
                entry = entry.copy(rev = confirmedRev),
                syncStatus = SyncStatuses.SYNCED,
            )
        )
        dao.deleteSyncItem(ownerSub, queueId)
    }
}
