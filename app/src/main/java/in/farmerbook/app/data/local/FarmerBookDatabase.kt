package `in`.farmerbook.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        BiltiEntity::class,
        BiltiLineEntity::class,
        KharchaEntity::class,
        StockEntity::class,
        StockThresholdEntity::class,
        SuchiEntity::class,
        SyncQueueEntity::class,
        PhotoQueueEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class FarmerBookDatabase : RoomDatabase() {
    abstract fun dao(): FarmerBookDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sync_queue ADD COLUMN entityType TEXT NOT NULL DEFAULT 'BILTI'")
                db.execSQL("ALTER TABLE photo_queue ADD COLUMN photoType TEXT NOT NULL DEFAULT 'BILTI'")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS kharchas (
                        ownerSub TEXT NOT NULL,
                        id TEXT NOT NULL,
                        dinakIso TEXT NOT NULL,
                        farm TEXT NOT NULL,
                        tarah TEXT NOT NULL,
                        bhag TEXT NOT NULL,
                        vivaran TEXT NOT NULL,
                        rakamStr TEXT NOT NULL,
                        billLink TEXT NOT NULL,
                        haalat TEXT NOT NULL,
                        rev INTEGER NOT NULL,
                        updatedAtIso TEXT NOT NULL,
                        syncStatus TEXT NOT NULL,
                        localPhotoPath TEXT NOT NULL,
                        photoUploadStatus TEXT NOT NULL,
                        PRIMARY KEY(ownerSub, id)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_kharchas_ownerSub ON kharchas(ownerSub)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS stocks (
                        ownerSub TEXT NOT NULL,
                        id TEXT NOT NULL,
                        dinakIso TEXT NOT NULL,
                        farm TEXT NOT NULL,
                        naam TEXT NOT NULL,
                        tarah TEXT NOT NULL,
                        matraStr TEXT NOT NULL,
                        unitCode TEXT NOT NULL,
                        rateStr TEXT,
                        vivaran TEXT NOT NULL,
                        haalat TEXT NOT NULL,
                        rev INTEGER NOT NULL,
                        updatedAtIso TEXT NOT NULL,
                        syncStatus TEXT NOT NULL,
                        PRIMARY KEY(ownerSub, id)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_stocks_ownerSub ON stocks(ownerSub)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS stock_thresholds (
                        ownerSub TEXT NOT NULL,
                        groupKey TEXT NOT NULL,
                        thresholdBaseQtyStr TEXT NOT NULL,
                        unitCode TEXT NOT NULL,
                        PRIMARY KEY(ownerSub, groupKey)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_stock_thresholds_ownerSub ON stock_thresholds(ownerSub)")
            }
        }

        @Volatile
        private var INSTANCE: FarmerBookDatabase? = null

        fun getInstance(context: Context): FarmerBookDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    FarmerBookDatabase::class.java,
                    "farmerbook_local_cache.db",
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
    }
}
