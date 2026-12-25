package `in`.farmerbook.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface FarmerBookDao {

    // ===== Biltis & Lines =====

    @Query("SELECT * FROM biltis WHERE ownerSub = :ownerSub ORDER BY dinakIso DESC, biltiNo DESC")
    fun observeBiltis(ownerSub: String): Flow<List<BiltiEntity>>

    @Query("SELECT * FROM bilti_lines WHERE ownerSub = :ownerSub ORDER BY orderIndex ASC")
    fun observeLines(ownerSub: String): Flow<List<BiltiLineEntity>>

    @Query("SELECT * FROM biltis WHERE ownerSub = :ownerSub ORDER BY dinakIso DESC, biltiNo DESC")
    suspend fun getBiltis(ownerSub: String): List<BiltiEntity>

    @Query("SELECT * FROM bilti_lines WHERE ownerSub = :ownerSub AND biltiId = :biltiId ORDER BY orderIndex ASC")
    suspend fun getLinesForBilti(ownerSub: String, biltiId: String): List<BiltiLineEntity>

    @Query("SELECT * FROM biltis WHERE ownerSub = :ownerSub AND biltiId = :biltiId LIMIT 1")
    suspend fun getBilti(ownerSub: String, biltiId: String): BiltiEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBiltis(biltis: List<BiltiEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBilti(bilti: BiltiEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLines(lines: List<BiltiLineEntity>)

    @Query("DELETE FROM bilti_lines WHERE ownerSub = :ownerSub AND biltiId = :biltiId")
    suspend fun deleteLinesForBilti(ownerSub: String, biltiId: String)

    @Query("DELETE FROM biltis WHERE ownerSub = :ownerSub")
    suspend fun clearBiltis(ownerSub: String)

    @Query("DELETE FROM bilti_lines WHERE ownerSub = :ownerSub")
    suspend fun clearLines(ownerSub: String)

    @Query("UPDATE biltis SET syncStatus = :status WHERE ownerSub = :ownerSub AND biltiId = :biltiId")
    suspend fun updateBiltiSyncStatus(ownerSub: String, biltiId: String, status: String)

    @Query("UPDATE biltis SET photoLink = :link, photoUploadStatus = :status WHERE ownerSub = :ownerSub AND biltiId = :biltiId")
    suspend fun updateBiltiPhotoResult(ownerSub: String, biltiId: String, link: String, status: String)

    @Query("UPDATE biltis SET localPhotoPath = :path, photoUploadStatus = :status WHERE ownerSub = :ownerSub AND biltiId = :biltiId")
    suspend fun updateBiltiLocalPhoto(ownerSub: String, biltiId: String, path: String, status: String)

    @Transaction
    suspend fun saveBiltiWithLines(bilti: BiltiEntity, lines: List<BiltiLineEntity>) {
        upsertBilti(bilti)
        deleteLinesForBilti(bilti.ownerSub, bilti.biltiId)
        if (lines.isNotEmpty()) upsertLines(lines)
    }

    @Transaction
    suspend fun replaceRemoteSnapshotPreservingPending(
        ownerSub: String,
        remoteBiltis: List<BiltiEntity>,
        remoteLines: List<BiltiLineEntity>,
        pendingBiltiIds: Set<String>,
    ) {
        val currentMap = getBiltis(ownerSub).associateBy { it.biltiId }
        val toInsertBiltis = remoteBiltis.filter { it.biltiId !in pendingBiltiIds }.map { remote ->
            val prev = currentMap[remote.biltiId]
            remote.copy(
                localPhotoPath = prev?.localPhotoPath.orEmpty(),
                photoUploadStatus = when {
                    remote.photoLink.isNotBlank() -> PhotoStatuses.UPLOADED
                    prev?.photoUploadStatus == PhotoStatuses.PENDING -> PhotoStatuses.PENDING
                    prev?.photoUploadStatus == PhotoStatuses.FAILED -> PhotoStatuses.FAILED
                    else -> PhotoStatuses.NONE
                },
            )
        }
        val toInsertLines = remoteLines.filter { it.biltiId !in pendingBiltiIds }

        val keepIds = pendingBiltiIds + remoteBiltis.map { it.biltiId }.toSet()
        currentMap.keys.filter { it !in keepIds }.forEach { staleId ->
            deleteLinesForBilti(ownerSub, staleId)
            deleteBiltiById(ownerSub, staleId)
        }
        if (toInsertBiltis.isNotEmpty()) upsertBiltis(toInsertBiltis)
        toInsertBiltis.forEach { deleteLinesForBilti(ownerSub, it.biltiId) }
        if (toInsertLines.isNotEmpty()) upsertLines(toInsertLines)
    }

    @Query("DELETE FROM biltis WHERE ownerSub = :ownerSub AND biltiId = :biltiId")
    suspend fun deleteBiltiById(ownerSub: String, biltiId: String)

    // ===== Suchi =====

    @Query("SELECT * FROM suchi WHERE ownerSub = :ownerSub AND active = 1")
    fun observeSuchi(ownerSub: String): Flow<List<SuchiEntity>>

    @Query("SELECT * FROM suchi WHERE ownerSub = :ownerSub")
    suspend fun getSuchi(ownerSub: String): List<SuchiEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSuchi(items: List<SuchiEntity>)

    @Query("DELETE FROM suchi WHERE ownerSub = :ownerSub")
    suspend fun clearSuchi(ownerSub: String)

    // ===== Sync Queue =====

    @Query("SELECT * FROM sync_queue WHERE ownerSub = :ownerSub ORDER BY createdAtMs ASC")
    fun observeSyncQueue(ownerSub: String): Flow<List<SyncQueueEntity>>

    @Query("SELECT * FROM sync_queue WHERE ownerSub = :ownerSub ORDER BY createdAtMs ASC")
    suspend fun getSyncQueue(ownerSub: String): List<SyncQueueEntity>

    @Query("SELECT * FROM sync_queue WHERE ownerSub = :ownerSub AND status IN ('PENDING','FAILED') ORDER BY createdAtMs ASC")
    suspend fun getRunnableSyncItems(ownerSub: String): List<SyncQueueEntity>

    @Query("SELECT DISTINCT entityId FROM sync_queue WHERE ownerSub = :ownerSub")
    suspend fun getQueuedEntityIds(ownerSub: String): List<String>

    @Query("SELECT * FROM sync_queue WHERE ownerSub = :ownerSub AND queueId = :queueId LIMIT 1")
    suspend fun getSyncItem(ownerSub: String, queueId: String): SyncQueueEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSyncItem(item: SyncQueueEntity)

    @Query("DELETE FROM sync_queue WHERE ownerSub = :ownerSub AND queueId = :queueId")
    suspend fun deleteSyncItem(ownerSub: String, queueId: String)

    @Query("DELETE FROM sync_queue WHERE ownerSub = :ownerSub")
    suspend fun clearSyncQueue(ownerSub: String)

    @Query("UPDATE sync_queue SET status = 'PENDING', attempts = 0, lastError = '' WHERE ownerSub = :ownerSub AND status = 'FAILED'")
    suspend fun resetFailedSyncItems(ownerSub: String)

    // ===== Photo Queue =====

    @Query("SELECT * FROM photo_queue WHERE ownerSub = :ownerSub ORDER BY createdAtMs ASC")
    fun observePhotoQueue(ownerSub: String): Flow<List<PhotoQueueEntity>>

    @Query("SELECT * FROM photo_queue WHERE ownerSub = :ownerSub AND status IN ('PENDING','FAILED') ORDER BY createdAtMs ASC")
    suspend fun getRunnablePhotoItems(ownerSub: String): List<PhotoQueueEntity>

    @Query("SELECT COUNT(*) FROM photo_queue WHERE ownerSub = :ownerSub AND status IN ('PENDING','FAILED')")
    suspend fun countPendingPhotos(ownerSub: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPhotoItem(item: PhotoQueueEntity)

    @Query("DELETE FROM photo_queue WHERE ownerSub = :ownerSub AND photoId = :photoId")
    suspend fun deletePhotoItem(ownerSub: String, photoId: String)

    @Query("DELETE FROM photo_queue WHERE ownerSub = :ownerSub AND biltiId = :biltiId")
    suspend fun deletePhotoItemsForBilti(ownerSub: String, biltiId: String)

    @Query("DELETE FROM photo_queue WHERE ownerSub = :ownerSub")
    suspend fun clearPhotoQueue(ownerSub: String)

    @Query("UPDATE photo_queue SET status = 'PENDING', attempts = 0, lastError = '' WHERE ownerSub = :ownerSub AND status = 'FAILED'")
    suspend fun resetFailedPhotoItems(ownerSub: String)

    // ===== Phase 5: Kharchas =====

    @Query("SELECT * FROM kharchas WHERE ownerSub = :ownerSub ORDER BY dinakIso DESC")
    fun observeKharchas(ownerSub: String): Flow<List<KharchaEntity>>

    @Query("SELECT * FROM kharchas WHERE ownerSub = :ownerSub")
    suspend fun getKharchas(ownerSub: String): List<KharchaEntity>

    @Query("SELECT * FROM kharchas WHERE ownerSub = :ownerSub AND id = :id LIMIT 1")
    suspend fun getKharcha(ownerSub: String, id: String): KharchaEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertKharcha(entity: KharchaEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertKharchas(entities: List<KharchaEntity>)

    @Query("DELETE FROM kharchas WHERE ownerSub = :ownerSub AND id = :id")
    suspend fun deleteKharchaById(ownerSub: String, id: String)

    @Query("UPDATE kharchas SET syncStatus = :status WHERE ownerSub = :ownerSub AND id = :id")
    suspend fun updateKharchaSyncStatus(ownerSub: String, id: String, status: String)

    @Query("UPDATE kharchas SET billLink = :link, photoUploadStatus = :status WHERE ownerSub = :ownerSub AND id = :id")
    suspend fun updateKharchaPhotoResult(ownerSub: String, id: String, link: String, status: String)

    @Query("UPDATE kharchas SET localPhotoPath = :path, photoUploadStatus = :status WHERE ownerSub = :ownerSub AND id = :id")
    suspend fun updateKharchaLocalPhoto(ownerSub: String, id: String, path: String, status: String)

    @Query("DELETE FROM kharchas WHERE ownerSub = :ownerSub")
    suspend fun clearKharchas(ownerSub: String)

    @Transaction
    suspend fun replaceRemoteKharchasPreservingPending(
        ownerSub: String,
        remote: List<KharchaEntity>,
        pendingIds: Set<String>,
    ) {
        val currentMap = getKharchas(ownerSub).associateBy { it.id }
        val toInsert = remote.filter { it.id !in pendingIds }.map { r ->
            val prev = currentMap[r.id]
            r.copy(
                localPhotoPath = prev?.localPhotoPath.orEmpty(),
                photoUploadStatus = when {
                    r.billLink.isNotBlank() -> PhotoStatuses.UPLOADED
                    prev?.photoUploadStatus == PhotoStatuses.PENDING -> PhotoStatuses.PENDING
                    prev?.photoUploadStatus == PhotoStatuses.FAILED -> PhotoStatuses.FAILED
                    else -> PhotoStatuses.NONE
                },
            )
        }
        val keepIds = pendingIds + remote.map { it.id }.toSet()
        currentMap.keys.filter { it !in keepIds }.forEach { deleteKharchaById(ownerSub, it) }
        if (toInsert.isNotEmpty()) upsertKharchas(toInsert)
    }

    // ===== Phase 5: Stocks =====

    @Query("SELECT * FROM stocks WHERE ownerSub = :ownerSub ORDER BY dinakIso DESC")
    fun observeStocks(ownerSub: String): Flow<List<StockEntity>>

    @Query("SELECT * FROM stocks WHERE ownerSub = :ownerSub")
    suspend fun getStocks(ownerSub: String): List<StockEntity>

    @Query("SELECT * FROM stocks WHERE ownerSub = :ownerSub AND id = :id LIMIT 1")
    suspend fun getStock(ownerSub: String, id: String): StockEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStock(entity: StockEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStocks(entities: List<StockEntity>)

    @Query("DELETE FROM stocks WHERE ownerSub = :ownerSub AND id = :id")
    suspend fun deleteStockById(ownerSub: String, id: String)

    @Query("UPDATE stocks SET syncStatus = :status WHERE ownerSub = :ownerSub AND id = :id")
    suspend fun updateStockSyncStatus(ownerSub: String, id: String, status: String)

    @Query("DELETE FROM stocks WHERE ownerSub = :ownerSub")
    suspend fun clearStocks(ownerSub: String)

    @Transaction
    suspend fun replaceRemoteStocksPreservingPending(
        ownerSub: String,
        remote: List<StockEntity>,
        pendingIds: Set<String>,
    ) {
        val currentIds = getStocks(ownerSub).map { it.id }.toSet()
        val toInsert = remote.filter { it.id !in pendingIds }
        val keepIds = pendingIds + remote.map { it.id }.toSet()
        currentIds.filter { it !in keepIds }.forEach { deleteStockById(ownerSub, it) }
        if (toInsert.isNotEmpty()) upsertStocks(toInsert)
    }

    // ===== Phase 5: Per-medicine Low Stock Thresholds =====

    @Query("SELECT * FROM stock_thresholds WHERE ownerSub = :ownerSub")
    fun observeThresholds(ownerSub: String): Flow<List<StockThresholdEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertThreshold(entity: StockThresholdEntity)

    @Query("DELETE FROM stock_thresholds WHERE ownerSub = :ownerSub")
    suspend fun clearThresholds(ownerSub: String)

    // ===== Full account wipe (Logout / switch) =====

    @Transaction
    suspend fun clearAccountData(ownerSub: String) {
        clearBiltis(ownerSub)
        clearLines(ownerSub)
        clearKharchas(ownerSub)
        clearStocks(ownerSub)
        clearThresholds(ownerSub)
        clearSuchi(ownerSub)
        clearSyncQueue(ownerSub)
        clearPhotoQueue(ownerSub)
    }
}
