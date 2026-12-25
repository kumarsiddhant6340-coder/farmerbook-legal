package `in`.farmerbook.app.data.sync

import android.content.Context
import `in`.farmerbook.app.data.local.BiltiEntity
import `in`.farmerbook.app.data.local.BiltiEntityMapper
import `in`.farmerbook.app.data.local.BiltiLineEntity
import `in`.farmerbook.app.data.local.EntityTypes
import `in`.farmerbook.app.data.local.FarmerBookDatabase
import `in`.farmerbook.app.data.local.Phase5EntityMapper
import `in`.farmerbook.app.data.local.PhotoQueueEntity
import `in`.farmerbook.app.data.local.PhotoStatuses
import `in`.farmerbook.app.data.local.PhotoTypes
import `in`.farmerbook.app.data.local.QueueOperations
import `in`.farmerbook.app.data.local.StockThresholdEntity
import `in`.farmerbook.app.data.local.SuchiEntity
import `in`.farmerbook.app.data.local.SyncQueueEntity
import `in`.farmerbook.app.data.local.SyncStatuses
import `in`.farmerbook.app.domain.Bilti
import `in`.farmerbook.app.domain.KharchaEntry
import `in`.farmerbook.app.domain.NameNormalizer
import `in`.farmerbook.app.domain.ParsedSheetData
import `in`.farmerbook.app.domain.RecordStatus
import `in`.farmerbook.app.domain.StockEntry
import `in`.farmerbook.app.domain.StockUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.io.File
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

data class LocalBiltiMeta(
    val syncStatus: String,
    val localPhotoPath: String,
    val photoUploadStatus: String,
)

data class RealCachedSnapshot(
    val biltis: List<Bilti>,
    val metaById: Map<String, LocalBiltiMeta>,
    val kharchas: List<KharchaEntry>,
    val kharchaMetaById: Map<String, LocalBiltiMeta>,
    val stocks: List<StockEntry>,
    val stockSyncStatusById: Map<String, String>,
    val thresholdsByGroupKey: Map<String, BigDecimal>,
    val suchi: List<SuchiEntity>,
    val queue: List<SyncQueueEntity>,
    val photos: List<PhotoQueueEntity>,
) {
    val pendingDataCount: Int get() = queue.count { it.status == SyncStatuses.PENDING || it.status == SyncStatuses.FAILED }
    val failedDataCount: Int get() = queue.count { it.status == SyncStatuses.FAILED }
    val conflictItems: List<SyncQueueEntity> get() = queue.filter { it.status == SyncStatuses.CONFLICT }
    val pendingPhotoCount: Int get() = photos.count { it.status == PhotoStatuses.PENDING || it.status == PhotoStatuses.FAILED }
    val failedPhotoCount: Int get() = photos.count { it.status == PhotoStatuses.FAILED }
    val totalUnsyncedCount: Int get() = queue.size + photos.count { it.status != PhotoStatuses.UPLOADED }
}

/**
 * Single point of truth for REAL Google Sheet Room cache and persistent queues.
 * STRICT ISOLATION: Demo mode NEVER calls any method on this repository.
 */
class RealSheetRepository(context: Context) {

    private val appContext = context.applicationContext
    private val dao = FarmerBookDatabase.getInstance(appContext).dao()
    val syncEngine = FarmerBookSyncEngine(dao)

    fun observeSnapshot(ownerSub: String): Flow<RealCachedSnapshot> {
        val coreFlow = combine(
            dao.observeBiltis(ownerSub),
            dao.observeLines(ownerSub),
            dao.observeSuchi(ownerSub),
            dao.observeSyncQueue(ownerSub),
            dao.observePhotoQueue(ownerSub),
        ) { biltis, lines, suchi, queue, photos ->
            CorePart(biltis, lines, suchi, queue, photos)
        }
        val phase5Flow = combine(
            dao.observeKharchas(ownerSub),
            dao.observeStocks(ownerSub),
            dao.observeThresholds(ownerSub),
        ) { kharchas, stocks, thresholds ->
            Phase5Part(kharchas, stocks, thresholds)
        }
        return combine(coreFlow, phase5Flow) { core, p5 ->
            val linesByBilti = core.lines.groupBy { it.biltiId }
            val domainBiltis = core.biltis.map { entity ->
                BiltiEntityMapper.toDomain(entity, linesByBilti[entity.biltiId].orEmpty())
            }
            val meta = core.biltis.associate {
                it.biltiId to LocalBiltiMeta(
                    syncStatus = it.syncStatus,
                    localPhotoPath = it.localPhotoPath,
                    photoUploadStatus = it.photoUploadStatus,
                )
            }
            val kharchaMeta = p5.kharchas.associate {
                it.id to LocalBiltiMeta(
                    syncStatus = it.syncStatus,
                    localPhotoPath = it.localPhotoPath,
                    photoUploadStatus = it.photoUploadStatus,
                )
            }
            val thresholdsMap = p5.thresholds.mapNotNull { t ->
                t.thresholdBaseQtyStr.toBigDecimalOrNull()?.let { t.groupKey to it }
            }.toMap()
            RealCachedSnapshot(
                biltis = domainBiltis,
                metaById = meta,
                kharchas = p5.kharchas.map { Phase5EntityMapper.toKharchaDomain(it) },
                kharchaMetaById = kharchaMeta,
                stocks = p5.stocks.map { Phase5EntityMapper.toStockDomain(it) },
                stockSyncStatusById = p5.stocks.associate { it.id to it.syncStatus },
                thresholdsByGroupKey = thresholdsMap,
                suchi = core.suchi,
                queue = core.queue,
                photos = core.photos,
            )
        }
    }

    private data class CorePart(
        val biltis: List<BiltiEntity>,
        val lines: List<BiltiLineEntity>,
        val suchi: List<SuchiEntity>,
        val queue: List<SyncQueueEntity>,
        val photos: List<PhotoQueueEntity>,
    )

    private data class Phase5Part(
        val kharchas: List<`in`.farmerbook.app.data.local.KharchaEntity>,
        val stocks: List<`in`.farmerbook.app.data.local.StockEntity>,
        val thresholds: List<StockThresholdEntity>,
    )

    suspend fun cacheRemoteSnapshot(ownerSub: String, parsed: ParsedSheetData) {
        val pendingIds = dao.getQueuedEntityIds(ownerSub).toSet()

        val remoteEntities = mutableListOf<BiltiEntity>()
        val remoteLines = mutableListOf<BiltiLineEntity>()
        parsed.biltis.forEach { b ->
            val (h, ls) = BiltiEntityMapper.toEntityPair(
                ownerSub = ownerSub,
                bilti = b,
                syncStatus = SyncStatuses.SYNCED,
                photoUploadStatus = if (b.photoLink.isNotBlank()) PhotoStatuses.UPLOADED else PhotoStatuses.NONE,
            )
            remoteEntities += h
            remoteLines += ls
        }
        dao.replaceRemoteSnapshotPreservingPending(
            ownerSub = ownerSub,
            remoteBiltis = remoteEntities,
            remoteLines = remoteLines,
            pendingBiltiIds = pendingIds,
        )

        val remoteKharchas = parsed.kharchas.filter { !it.isFromStock }.map { k ->
            Phase5EntityMapper.toKharchaEntity(
                ownerSub = ownerSub,
                entry = k,
                syncStatus = SyncStatuses.SYNCED,
                photoUploadStatus = if (k.billLink.isNotBlank()) PhotoStatuses.UPLOADED else PhotoStatuses.NONE,
            )
        }
        dao.replaceRemoteKharchasPreservingPending(ownerSub, remoteKharchas, pendingIds)

        val remoteStocks = parsed.stocks.map { s ->
            Phase5EntityMapper.toStockEntity(
                ownerSub = ownerSub,
                entry = s,
                syncStatus = SyncStatuses.SYNCED,
            )
        }
        dao.replaceRemoteStocksPreservingPending(ownerSub, remoteStocks, pendingIds)

        val suchiEntities = mutableListOf<SuchiEntity>()
        parsed.parties.forEach {
            suchiEntities += SuchiEntity(BiltiEntityMapper.suchiKeyId(ownerSub, "PARTY", it), ownerSub, "PARTY", it, "")
        }
        parsed.farms.forEach {
            suchiEntities += SuchiEntity(BiltiEntityMapper.suchiKeyId(ownerSub, "FARM", it), ownerSub, "FARM", it, "")
        }
        parsed.maals.forEach {
            suchiEntities += SuchiEntity(BiltiEntityMapper.suchiKeyId(ownerSub, "MAAL", it), ownerSub, "MAAL", it, "")
        }
        parsed.bhags.forEach {
            suchiEntities += SuchiEntity(BiltiEntityMapper.suchiKeyId(ownerSub, "BHAG", it), ownerSub, "BHAG", it, "")
        }
        parsed.varietiesByMaal.forEach { (maalKey, vars) ->
            vars.forEach { v ->
                suchiEntities += SuchiEntity(BiltiEntityMapper.suchiKeyId(ownerSub, "VARIETY", v), ownerSub, "VARIETY", v, maalKey)
            }
        }
        if (suchiEntities.isNotEmpty()) dao.upsertSuchi(suchiEntities)
    }

    // ===== Bilti CRUD =====

    suspend fun enqueueCreateOrEdit(
        ownerSub: String,
        bilti: Bilti,
        existingBilti: Bilti?,
        compressedPhotoFile: File?,
        wifiOnlyPhoto: Boolean,
    ) {
        val nowIso = Instant.now().toString()
        val isCreate = existingBilti == null
        val baseRev = existingBilti?.rev ?: 0
        val targetRev = if (isCreate) 1 else baseRev + 1
        val normalizedBilti = bilti.copy(
            rev = targetRev,
            updatedAtIso = nowIso,
            lines = bilti.lines.mapIndexed { idx, line ->
                line.copy(order = idx + 1, biltiId = bilti.biltiId, rev = targetRev)
            },
        )

        val existingEntity = dao.getBilti(ownerSub, normalizedBilti.biltiId)
        val photoPath = compressedPhotoFile?.absolutePath ?: existingEntity?.localPhotoPath.orEmpty()
        val photoStatus = when {
            compressedPhotoFile != null -> PhotoStatuses.PENDING
            normalizedBilti.photoLink.isNotBlank() -> PhotoStatuses.UPLOADED
            else -> existingEntity?.photoUploadStatus ?: PhotoStatuses.NONE
        }

        val (header, lines) = BiltiEntityMapper.toEntityPair(
            ownerSub = ownerSub,
            bilti = normalizedBilti,
            syncStatus = SyncStatuses.PENDING,
            localPhotoPath = photoPath,
            photoUploadStatus = photoStatus,
        )
        dao.saveBiltiWithLines(header, lines)

        val newSuchiItems = buildNewSuchiItems(ownerSub, normalizedBilti)
        persistNewSuchi(ownerSub, newSuchiItems)

        dao.upsertSyncItem(
            SyncQueueEntity(
                queueId = UUID.randomUUID().toString(),
                ownerSub = ownerSub,
                entityId = normalizedBilti.biltiId,
                entityType = EntityTypes.BILTI,
                operation = if (isCreate) QueueOperations.CREATE else QueueOperations.UPDATE,
                baseRev = baseRev,
                targetRev = targetRev,
                payloadJson = BiltiEntityMapper.biltiToJson(normalizedBilti),
                oldSnapshotJson = existingBilti?.let { BiltiEntityMapper.biltiToJson(it) }.orEmpty(),
                newSuchiJson = BiltiEntityMapper.suchiListToJson(newSuchiItems),
                status = SyncStatuses.PENDING,
            )
        )

        if (compressedPhotoFile != null) {
            dao.deletePhotoItemsForBilti(ownerSub, normalizedBilti.biltiId)
            dao.upsertPhotoItem(
                PhotoQueueEntity(
                    photoId = UUID.randomUUID().toString(),
                    ownerSub = ownerSub,
                    biltiId = normalizedBilti.biltiId,
                    localPath = compressedPhotoFile.absolutePath,
                    status = PhotoStatuses.PENDING,
                    photoType = PhotoTypes.BILTI,
                )
            )
        }

        FarmerBookSyncWorker.enqueueDataSync(appContext)
        if (compressedPhotoFile != null) {
            FarmerBookSyncWorker.enqueuePhotoSync(appContext, wifiOnlyPhoto)
        }
    }

    suspend fun enqueueStatusChange(
        ownerSub: String,
        existingBilti: Bilti,
        newStatus: RecordStatus,
    ) {
        val nowIso = Instant.now().toString()
        val targetRev = existingBilti.rev + 1
        val updated = existingBilti.copy(
            haalat = newStatus,
            rev = targetRev,
            updatedAtIso = nowIso,
            lines = existingBilti.lines.map { it.copy(haalat = newStatus, rev = targetRev) },
        )
        val prevEntity = dao.getBilti(ownerSub, existingBilti.biltiId)
        val (header, lines) = BiltiEntityMapper.toEntityPair(
            ownerSub = ownerSub,
            bilti = updated,
            syncStatus = SyncStatuses.PENDING,
            localPhotoPath = prevEntity?.localPhotoPath.orEmpty(),
            photoUploadStatus = prevEntity?.photoUploadStatus ?: PhotoStatuses.NONE,
        )
        dao.saveBiltiWithLines(header, lines)

        dao.upsertSyncItem(
            SyncQueueEntity(
                queueId = UUID.randomUUID().toString(),
                ownerSub = ownerSub,
                entityId = updated.biltiId,
                entityType = EntityTypes.BILTI,
                operation = if (newStatus == RecordStatus.KACHRA) QueueOperations.TRASH else QueueOperations.RESTORE,
                baseRev = existingBilti.rev,
                targetRev = targetRev,
                payloadJson = BiltiEntityMapper.biltiToJson(updated),
                oldSnapshotJson = BiltiEntityMapper.biltiToJson(existingBilti),
                status = SyncStatuses.PENDING,
            )
        )
        FarmerBookSyncWorker.enqueueDataSync(appContext)
    }

    suspend fun enqueueFillAmounts(
        ownerSub: String,
        existingBilti: Bilti,
        amounts: Map<String, Pair<BigDecimal?, BigDecimal?>>,
    ) {
        val nowIso = Instant.now().toString()
        val targetRev = existingBilti.rev + 1
        val updatedLines = existingBilti.lines.map { line ->
            val pair = amounts[line.lineId]
            if (pair == null) {
                line.copy(rev = targetRev)
            } else {
                line.copy(
                    rate = pair.first,
                    rakam = pair.second,
                    rakamManuallyEdited = pair.second != null,
                    rev = targetRev,
                )
            }
        }
        val updated = existingBilti.copy(
            lines = updatedLines,
            rev = targetRev,
            updatedAtIso = nowIso,
        )
        val prevEntity = dao.getBilti(ownerSub, existingBilti.biltiId)
        val (header, lines) = BiltiEntityMapper.toEntityPair(
            ownerSub = ownerSub,
            bilti = updated,
            syncStatus = SyncStatuses.PENDING,
            localPhotoPath = prevEntity?.localPhotoPath.orEmpty(),
            photoUploadStatus = prevEntity?.photoUploadStatus ?: PhotoStatuses.NONE,
        )
        dao.saveBiltiWithLines(header, lines)

        dao.upsertSyncItem(
            SyncQueueEntity(
                queueId = UUID.randomUUID().toString(),
                ownerSub = ownerSub,
                entityId = updated.biltiId,
                entityType = EntityTypes.BILTI,
                operation = QueueOperations.FILL_AMOUNT,
                baseRev = existingBilti.rev,
                targetRev = targetRev,
                payloadJson = BiltiEntityMapper.biltiToJson(updated),
                oldSnapshotJson = BiltiEntityMapper.biltiToJson(existingBilti),
                status = SyncStatuses.PENDING,
            )
        )
        FarmerBookSyncWorker.enqueueDataSync(appContext)
    }

    suspend fun enqueuePhotoOnly(
        ownerSub: String,
        biltiId: String,
        compressedPhotoFile: File,
        wifiOnlyPhoto: Boolean,
    ) {
        dao.updateBiltiLocalPhoto(ownerSub, biltiId, compressedPhotoFile.absolutePath, PhotoStatuses.PENDING)
        dao.deletePhotoItemsForBilti(ownerSub, biltiId)
        dao.upsertPhotoItem(
            PhotoQueueEntity(
                photoId = UUID.randomUUID().toString(),
                ownerSub = ownerSub,
                biltiId = biltiId,
                localPath = compressedPhotoFile.absolutePath,
                status = PhotoStatuses.PENDING,
                photoType = PhotoTypes.BILTI,
            )
        )
        FarmerBookSyncWorker.enqueuePhotoSync(appContext, wifiOnlyPhoto)
    }

    // ===== Phase 5: Kharcha CRUD (NEVER persists virtual "[stock se]" entries) =====

    suspend fun enqueueKharchaSave(
        ownerSub: String,
        entry: KharchaEntry,
        existing: KharchaEntry?,
        compressedBillFile: File?,
        wifiOnlyPhoto: Boolean,
    ) {
        if (entry.isFromStock) return
        val nowIso = Instant.now().toString()
        val isCreate = existing == null
        val baseRev = existing?.rev ?: 0
        val targetRev = if (isCreate) 1 else baseRev + 1
        val normalized = entry.copy(rev = targetRev, updatedAtIso = nowIso, isFromStock = false)

        val prevEntity = dao.getKharcha(ownerSub, normalized.id)
        val photoPath = compressedBillFile?.absolutePath ?: prevEntity?.localPhotoPath.orEmpty()
        val photoStatus = when {
            compressedBillFile != null -> PhotoStatuses.PENDING
            normalized.billLink.isNotBlank() -> PhotoStatuses.UPLOADED
            else -> prevEntity?.photoUploadStatus ?: PhotoStatuses.NONE
        }

        dao.upsertKharcha(
            Phase5EntityMapper.toKharchaEntity(
                ownerSub = ownerSub,
                entry = normalized,
                syncStatus = SyncStatuses.PENDING,
                localPhotoPath = photoPath,
                photoUploadStatus = photoStatus,
            )
        )

        val newSuchiItems = buildNewSuchiForKharcha(ownerSub, normalized)
        persistNewSuchi(ownerSub, newSuchiItems)

        dao.upsertSyncItem(
            SyncQueueEntity(
                queueId = UUID.randomUUID().toString(),
                ownerSub = ownerSub,
                entityId = normalized.id,
                entityType = EntityTypes.KHARCHA,
                operation = if (isCreate) QueueOperations.CREATE else QueueOperations.UPDATE,
                baseRev = baseRev,
                targetRev = targetRev,
                payloadJson = Phase5EntityMapper.kharchaToJson(normalized),
                oldSnapshotJson = existing?.let { Phase5EntityMapper.kharchaToJson(it) }.orEmpty(),
                newSuchiJson = BiltiEntityMapper.suchiListToJson(newSuchiItems),
                status = SyncStatuses.PENDING,
            )
        )

        if (compressedBillFile != null) {
            dao.deletePhotoItemsForBilti(ownerSub, normalized.id)
            dao.upsertPhotoItem(
                PhotoQueueEntity(
                    photoId = UUID.randomUUID().toString(),
                    ownerSub = ownerSub,
                    biltiId = normalized.id,
                    localPath = compressedBillFile.absolutePath,
                    status = PhotoStatuses.PENDING,
                    photoType = PhotoTypes.BILL,
                )
            )
        }

        FarmerBookSyncWorker.enqueueDataSync(appContext)
        if (compressedBillFile != null) {
            FarmerBookSyncWorker.enqueuePhotoSync(appContext, wifiOnlyPhoto)
        }
    }

    suspend fun enqueueKharchaStatusChange(
        ownerSub: String,
        existing: KharchaEntry,
        newStatus: RecordStatus,
    ) {
        if (existing.isFromStock) return
        val nowIso = Instant.now().toString()
        val targetRev = existing.rev + 1
        val updated = existing.copy(haalat = newStatus, rev = targetRev, updatedAtIso = nowIso, isFromStock = false)
        val prevEntity = dao.getKharcha(ownerSub, existing.id)
        dao.upsertKharcha(
            Phase5EntityMapper.toKharchaEntity(
                ownerSub = ownerSub,
                entry = updated,
                syncStatus = SyncStatuses.PENDING,
                localPhotoPath = prevEntity?.localPhotoPath.orEmpty(),
                photoUploadStatus = prevEntity?.photoUploadStatus ?: PhotoStatuses.NONE,
            )
        )
        dao.upsertSyncItem(
            SyncQueueEntity(
                queueId = UUID.randomUUID().toString(),
                ownerSub = ownerSub,
                entityId = updated.id,
                entityType = EntityTypes.KHARCHA,
                operation = if (newStatus == RecordStatus.KACHRA) QueueOperations.TRASH else QueueOperations.RESTORE,
                baseRev = existing.rev,
                targetRev = targetRev,
                payloadJson = Phase5EntityMapper.kharchaToJson(updated),
                oldSnapshotJson = Phase5EntityMapper.kharchaToJson(existing),
                status = SyncStatuses.PENDING,
            )
        )
        FarmerBookSyncWorker.enqueueDataSync(appContext)
    }

    // ===== Phase 5: Stock CRUD =====

    suspend fun enqueueStockSave(
        ownerSub: String,
        entry: StockEntry,
        existing: StockEntry?,
    ) {
        val nowIso = Instant.now().toString()
        val isCreate = existing == null
        val baseRev = existing?.rev ?: 0
        val targetRev = if (isCreate) 1 else baseRev + 1
        val normalized = entry.copy(rev = targetRev, updatedAtIso = nowIso)

        dao.upsertStock(
            Phase5EntityMapper.toStockEntity(
                ownerSub = ownerSub,
                entry = normalized,
                syncStatus = SyncStatuses.PENDING,
            )
        )

        val newSuchiItems = buildNewSuchiForStock(ownerSub, normalized)
        persistNewSuchi(ownerSub, newSuchiItems)

        dao.upsertSyncItem(
            SyncQueueEntity(
                queueId = UUID.randomUUID().toString(),
                ownerSub = ownerSub,
                entityId = normalized.id,
                entityType = EntityTypes.STOCK,
                operation = if (isCreate) QueueOperations.CREATE else QueueOperations.UPDATE,
                baseRev = baseRev,
                targetRev = targetRev,
                payloadJson = Phase5EntityMapper.stockToJson(normalized),
                oldSnapshotJson = existing?.let { Phase5EntityMapper.stockToJson(it) }.orEmpty(),
                newSuchiJson = BiltiEntityMapper.suchiListToJson(newSuchiItems),
                status = SyncStatuses.PENDING,
            )
        )
        FarmerBookSyncWorker.enqueueDataSync(appContext)
    }

    suspend fun enqueueStockStatusChange(
        ownerSub: String,
        existing: StockEntry,
        newStatus: RecordStatus,
    ) {
        val nowIso = Instant.now().toString()
        val targetRev = existing.rev + 1
        val updated = existing.copy(haalat = newStatus, rev = targetRev, updatedAtIso = nowIso)
        dao.upsertStock(
            Phase5EntityMapper.toStockEntity(
                ownerSub = ownerSub,
                entry = updated,
                syncStatus = SyncStatuses.PENDING,
            )
        )
        dao.upsertSyncItem(
            SyncQueueEntity(
                queueId = UUID.randomUUID().toString(),
                ownerSub = ownerSub,
                entityId = updated.id,
                entityType = EntityTypes.STOCK,
                operation = if (newStatus == RecordStatus.KACHRA) QueueOperations.TRASH else QueueOperations.RESTORE,
                baseRev = existing.rev,
                targetRev = targetRev,
                payloadJson = Phase5EntityMapper.stockToJson(updated),
                oldSnapshotJson = Phase5EntityMapper.stockToJson(existing),
                status = SyncStatuses.PENDING,
            )
        )
        FarmerBookSyncWorker.enqueueDataSync(appContext)
    }

    suspend fun saveStockThreshold(
        ownerSub: String,
        groupKey: String,
        thresholdBaseQty: BigDecimal,
        unit: StockUnit,
    ) {
        dao.upsertThreshold(
            StockThresholdEntity(
                ownerSub = ownerSub,
                groupKey = groupKey,
                thresholdBaseQtyStr = thresholdBaseQty.toPlainString(),
                unitCode = unit.code,
            )
        )
    }

    // ===== Conflict Resolution (all 3 EntityTypes, preserves Sheet old value in Badlav Log!) =====

    suspend fun resolveConflictKeepLocal(ownerSub: String, queueId: String) {
        val item = dao.getSyncItem(ownerSub, queueId) ?: return
        val nextRev = item.remoteRev + 1
        val nowIso = Instant.now().toString()
        // CRITICAL: keep Sheet's previous snapshot as oldSnapshotJson so Badlav Log records Sheet's old value!
        val preservedOldSnapshot = item.remoteSnapshotJson.ifBlank { item.oldSnapshotJson }

        when (item.entityType) {
            EntityTypes.KHARCHA -> {
                val local = Phase5EntityMapper.kharchaFromJson(item.payloadJson) ?: return
                val bumped = local.copy(rev = nextRev, updatedAtIso = nowIso, isFromStock = false)
                val prevEntity = dao.getKharcha(ownerSub, item.entityId)
                dao.upsertKharcha(
                    Phase5EntityMapper.toKharchaEntity(
                        ownerSub = ownerSub,
                        entry = bumped,
                        syncStatus = SyncStatuses.PENDING,
                        localPhotoPath = prevEntity?.localPhotoPath.orEmpty(),
                        photoUploadStatus = prevEntity?.photoUploadStatus ?: PhotoStatuses.NONE,
                    )
                )
                dao.upsertSyncItem(
                    item.copy(
                        baseRev = item.remoteRev,
                        targetRev = nextRev,
                        payloadJson = Phase5EntityMapper.kharchaToJson(bumped),
                        oldSnapshotJson = preservedOldSnapshot,
                        status = SyncStatuses.PENDING,
                        lastError = "",
                    )
                )
            }
            EntityTypes.STOCK -> {
                val local = Phase5EntityMapper.stockFromJson(item.payloadJson) ?: return
                val bumped = local.copy(rev = nextRev, updatedAtIso = nowIso)
                dao.upsertStock(
                    Phase5EntityMapper.toStockEntity(
                        ownerSub = ownerSub,
                        entry = bumped,
                        syncStatus = SyncStatuses.PENDING,
                    )
                )
                dao.upsertSyncItem(
                    item.copy(
                        baseRev = item.remoteRev,
                        targetRev = nextRev,
                        payloadJson = Phase5EntityMapper.stockToJson(bumped),
                        oldSnapshotJson = preservedOldSnapshot,
                        status = SyncStatuses.PENDING,
                        lastError = "",
                    )
                )
            }
            else -> {
                val localBilti = BiltiEntityMapper.biltiFromJson(item.payloadJson) ?: return
                val bumped = localBilti.copy(
                    rev = nextRev,
                    updatedAtIso = nowIso,
                    lines = localBilti.lines.map { it.copy(rev = nextRev) },
                )
                val prevEntity = dao.getBilti(ownerSub, item.entityId)
                val (h, ls) = BiltiEntityMapper.toEntityPair(
                    ownerSub = ownerSub,
                    bilti = bumped,
                    syncStatus = SyncStatuses.PENDING,
                    localPhotoPath = prevEntity?.localPhotoPath.orEmpty(),
                    photoUploadStatus = prevEntity?.photoUploadStatus ?: PhotoStatuses.NONE,
                )
                dao.saveBiltiWithLines(h, ls)
                dao.upsertSyncItem(
                    item.copy(
                        baseRev = item.remoteRev,
                        targetRev = nextRev,
                        payloadJson = BiltiEntityMapper.biltiToJson(bumped),
                        oldSnapshotJson = preservedOldSnapshot,
                        status = SyncStatuses.PENDING,
                        lastError = "",
                    )
                )
            }
        }
        FarmerBookSyncWorker.enqueueDataSync(appContext)
    }

    suspend fun resolveConflictKeepSheet(ownerSub: String, queueId: String) {
        val item = dao.getSyncItem(ownerSub, queueId) ?: return
        when (item.entityType) {
            EntityTypes.KHARCHA -> {
                val remote = Phase5EntityMapper.kharchaFromJson(item.remoteSnapshotJson)
                if (remote != null) {
                    val prevEntity = dao.getKharcha(ownerSub, item.entityId)
                    dao.upsertKharcha(
                        Phase5EntityMapper.toKharchaEntity(
                            ownerSub = ownerSub,
                            entry = remote,
                            syncStatus = SyncStatuses.SYNCED,
                            localPhotoPath = prevEntity?.localPhotoPath.orEmpty(),
                            photoUploadStatus = if (remote.billLink.isNotBlank()) PhotoStatuses.UPLOADED else prevEntity?.photoUploadStatus ?: PhotoStatuses.NONE,
                        )
                    )
                }
            }
            EntityTypes.STOCK -> {
                val remote = Phase5EntityMapper.stockFromJson(item.remoteSnapshotJson)
                if (remote != null) {
                    dao.upsertStock(
                        Phase5EntityMapper.toStockEntity(
                            ownerSub = ownerSub,
                            entry = remote,
                            syncStatus = SyncStatuses.SYNCED,
                        )
                    )
                }
            }
            else -> {
                val remoteBilti = BiltiEntityMapper.biltiFromJson(item.remoteSnapshotJson)
                if (remoteBilti != null) {
                    val prevEntity = dao.getBilti(ownerSub, item.entityId)
                    val (h, ls) = BiltiEntityMapper.toEntityPair(
                        ownerSub = ownerSub,
                        bilti = remoteBilti,
                        syncStatus = SyncStatuses.SYNCED,
                        localPhotoPath = prevEntity?.localPhotoPath.orEmpty(),
                        photoUploadStatus = if (remoteBilti.photoLink.isNotBlank()) PhotoStatuses.UPLOADED else prevEntity?.photoUploadStatus ?: PhotoStatuses.NONE,
                    )
                    dao.saveBiltiWithLines(h, ls)
                }
            }
        }
        dao.deleteSyncItem(ownerSub, queueId)
    }

    suspend fun retryFailedAndSyncNow(ownerSub: String, wifiOnlyPhoto: Boolean) {
        dao.resetFailedSyncItems(ownerSub)
        dao.resetFailedPhotoItems(ownerSub)
        FarmerBookSyncWorker.enqueueDataSync(appContext)
        FarmerBookSyncWorker.enqueuePhotoSync(appContext, wifiOnlyPhoto)
    }

    suspend fun countPendingItems(ownerSub: String): Int =
        dao.getSyncQueue(ownerSub).size + dao.countPendingPhotos(ownerSub)

    suspend fun wipeAccount(ownerSub: String) {
        if (ownerSub.isBlank()) return
        dao.clearAccountData(ownerSub)
        runCatching { File(appContext.filesDir, "pending_photos").deleteRecursively() }
    }

    suspend fun wipeAllLocalDataForAccountDelete(ownerSub: String) {
        if (ownerSub.isNotBlank()) {
            dao.clearAccountData(ownerSub)
        }
        runCatching { File(appContext.filesDir, "pending_photos").deleteRecursively() }
        runCatching { File(appContext.filesDir, "branding").deleteRecursively() }
        runCatching { File(appContext.cacheDir, "shared_pdfs").deleteRecursively() }
    }

    private suspend fun persistNewSuchi(ownerSub: String, newSuchiItems: List<Triple<String, String, String>>) {
        if (newSuchiItems.isEmpty()) return
        dao.upsertSuchi(
            newSuchiItems.map { (tarah, naam, parent) ->
                SuchiEntity(
                    keyId = BiltiEntityMapper.suchiKeyId(ownerSub, tarah, naam),
                    ownerSub = ownerSub,
                    tarah = tarah,
                    naam = naam,
                    parentMaal = parent,
                    active = true,
                    synced = false,
                )
            }
        )
    }

    private suspend fun buildNewSuchiItems(ownerSub: String, bilti: Bilti): List<Triple<String, String, String>> {
        val existingKeys = dao.getSuchi(ownerSub).map { it.keyId }.toSet()
        val candidates = mutableListOf<Triple<String, String, String>>()
        if (bilti.party.isNotBlank()) candidates += Triple("PARTY", bilti.party, "")
        if (bilti.farm.isNotBlank()) candidates += Triple("FARM", bilti.farm, "")
        bilti.lines.forEach { line ->
            if (line.maal.isNotBlank()) candidates += Triple("MAAL", line.maal, "")
            if (line.variety.isNotBlank()) candidates += Triple("VARIETY", line.variety, NameNormalizer.normalizeKey(line.maal))
        }
        return candidates.filter { (t, n, _) ->
            BiltiEntityMapper.suchiKeyId(ownerSub, t, n) !in existingKeys
        }.distinctBy { (t, n, _) -> BiltiEntityMapper.suchiKeyId(ownerSub, t, n) }
    }

    private suspend fun buildNewSuchiForKharcha(ownerSub: String, entry: KharchaEntry): List<Triple<String, String, String>> {
        val existingKeys = dao.getSuchi(ownerSub).map { it.keyId }.toSet()
        val candidates = buildList {
            if (entry.farm.isNotBlank()) add(Triple("FARM", entry.farm, ""))
            if (entry.bhag.isNotBlank()) add(Triple("BHAG", entry.bhag, ""))
        }
        return candidates.filter { (t, n, _) ->
            BiltiEntityMapper.suchiKeyId(ownerSub, t, n) !in existingKeys
        }
    }

    private suspend fun buildNewSuchiForStock(ownerSub: String, entry: StockEntry): List<Triple<String, String, String>> {
        val existingKeys = dao.getSuchi(ownerSub).map { it.keyId }.toSet()
        val candidates = buildList {
            if (entry.farm.isNotBlank()) add(Triple("FARM", entry.farm, ""))
        }
        return candidates.filter { (t, n, _) ->
            BiltiEntityMapper.suchiKeyId(ownerSub, t, n) !in existingKeys
        }
    }
}
