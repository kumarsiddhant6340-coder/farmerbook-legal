package `in`.farmerbook.app.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

object SyncStatuses {
    const val SYNCED = "SYNCED"
    const val PENDING = "PENDING"
    const val FAILED = "FAILED"
    const val CONFLICT = "CONFLICT"
}

object QueueOperations {
    const val CREATE = "CREATE"
    const val UPDATE = "UPDATE"
    const val TRASH = "TRASH"
    const val RESTORE = "RESTORE"
    const val FILL_AMOUNT = "FILL_AMOUNT"
    const val PHOTO_LINK = "PHOTO_LINK"
}

object PhotoStatuses {
    const val NONE = "NONE"
    const val PENDING = "PENDING"
    const val UPLOADED = "UPLOADED"
    const val FAILED = "FAILED"
}

object EntityTypes {
    const val BILTI = "BILTI"
    const val KHARCHA = "KHARCHA"
    const val STOCK = "STOCK"
}

object PhotoTypes {
    const val BILTI = "BILTI"
    const val BILL = "BILL"
}

@Entity(
    tableName = "biltis",
    primaryKeys = ["ownerSub", "biltiId"],
    indices = [Index("ownerSub")],
)
data class BiltiEntity(
    val ownerSub: String,
    val biltiId: String,
    val dinakIso: String,
    val party: String,
    val farm: String,
    val grahak: String,
    val biltiNo: String,
    val photoLink: String,
    val parapatStr: String?,
    val note: String,
    val haalat: String,
    val rev: Int,
    val updatedAtIso: String,
    val syncStatus: String = SyncStatuses.SYNCED,
    val localPhotoPath: String = "",
    val photoUploadStatus: String = PhotoStatuses.NONE,
)

@Entity(
    tableName = "bilti_lines",
    primaryKeys = ["ownerSub", "lineId"],
    indices = [Index("ownerSub", "biltiId")],
)
data class BiltiLineEntity(
    val ownerSub: String,
    val lineId: String,
    val biltiId: String,
    val orderIndex: Int,
    val maal: String,
    val prakar: String,
    val variety: String,
    val petiStr: String?,
    val wajanStr: String?,
    val rateStr: String?,
    val rateUnit: String,
    val rakamStr: String?,
    val rakamManuallyEdited: Boolean,
    val haalat: String,
    val rev: Int,
)

@Entity(
    tableName = "suchi",
    indices = [Index("ownerSub")],
)
data class SuchiEntity(
    @PrimaryKey val keyId: String,
    val ownerSub: String,
    val tarah: String,
    val naam: String,
    val parentMaal: String,
    val active: Boolean = true,
    val synced: Boolean = true,
)

@Entity(
    tableName = "sync_queue",
    indices = [Index("ownerSub", "status"), Index("ownerSub", "entityId")],
)
data class SyncQueueEntity(
    @PrimaryKey val queueId: String,
    val ownerSub: String,
    val entityId: String,
    val operation: String,
    val baseRev: Int,
    val targetRev: Int,
    val payloadJson: String,
    val oldSnapshotJson: String = "",
    val newSuchiJson: String = "",
    val status: String = SyncStatuses.PENDING,
    val attempts: Int = 0,
    val lastError: String = "",
    val remoteSnapshotJson: String = "",
    val remoteRev: Int = 0,
    val createdAtMs: Long = System.currentTimeMillis(),
    val entityType: String = EntityTypes.BILTI,
)

@Entity(
    tableName = "photo_queue",
    indices = [Index("ownerSub", "status"), Index("ownerSub", "biltiId")],
)
data class PhotoQueueEntity(
    @PrimaryKey val photoId: String,
    val ownerSub: String,
    val biltiId: String,
    val localPath: String,
    val driveFileId: String = "",
    val driveLink: String = "",
    val status: String = PhotoStatuses.PENDING,
    val attempts: Int = 0,
    val lastError: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
    val photoType: String = PhotoTypes.BILTI,
)

@Entity(
    tableName = "kharchas",
    primaryKeys = ["ownerSub", "id"],
    indices = [Index("ownerSub")],
)
data class KharchaEntity(
    val ownerSub: String,
    val id: String,
    val dinakIso: String,
    val farm: String,
    val tarah: String,
    val bhag: String,
    val vivaran: String,
    val rakamStr: String,
    val billLink: String,
    val haalat: String,
    val rev: Int,
    val updatedAtIso: String,
    val syncStatus: String = SyncStatuses.SYNCED,
    val localPhotoPath: String = "",
    val photoUploadStatus: String = PhotoStatuses.NONE,
)

@Entity(
    tableName = "stocks",
    primaryKeys = ["ownerSub", "id"],
    indices = [Index("ownerSub")],
)
data class StockEntity(
    val ownerSub: String,
    val id: String,
    val dinakIso: String,
    val farm: String,
    val naam: String,
    val tarah: String,
    val matraStr: String,
    val unitCode: String,
    val rateStr: String?, // null => "pata nahi", NEVER 0
    val vivaran: String,
    val haalat: String,
    val rev: Int,
    val updatedAtIso: String,
    val syncStatus: String = SyncStatuses.SYNCED,
)

@Entity(
    tableName = "stock_thresholds",
    primaryKeys = ["ownerSub", "groupKey"],
    indices = [Index("ownerSub")],
)
data class StockThresholdEntity(
    val ownerSub: String,
    val groupKey: String, // farmKey|naamKey|unitFamily
    val thresholdBaseQtyStr: String,
    val unitCode: String,
)
