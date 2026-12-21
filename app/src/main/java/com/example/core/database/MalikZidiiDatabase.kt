package com.example.core.database

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "cached_products",
    indices = [Index(value = ["sku"]), Index(value = ["barcode"]), Index(value = ["categoryId"])]
)
data class CachedProductEntity(
    @PrimaryKey val productId: String,
    val name: String,
    val description: String,
    val categoryId: String,
    val sku: String,
    val barcode: String,
    val sellingPricePaisa: Long,
    val stockQuantity: Long,
    val unit: String,
    val lowStockThreshold: Long,
    val taxRateBps: Long,
    val active: Boolean,
    val syncedAtMillis: Long
)

@Entity(
    tableName = "outbox_operations",
    indices = [Index(value = ["status"]), Index(value = ["operationId"], unique = true)]
)
data class OutboxOperationEntity(
    @PrimaryKey val operationId: String,
    val actorId: String,
    val operationType: String,
    val targetCollection: String,
    val payloadJson: String,
    val status: String, // PENDING, SYNCED, FAILED, CONFLICT
    val attemptCount: Int = 0,
    val lastError: String? = null,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "local_sales_history")
data class LocalSaleEntity(
    @PrimaryKey val operationId: String,
    val orderId: String,
    val customerId: String,
    val sellerId: String,
    val channel: String,
    val totalPaisa: Long,
    val paymentMethod: String,
    val syncStatus: String,
    val receiptText: String,
    val createdAtMillis: Long
)

@Dao
interface ProductCacheDao {
    @Query("SELECT * FROM cached_products WHERE active = 1 ORDER BY name ASC")
    fun observeActiveProducts(): Flow<List<CachedProductEntity>>

    @Query("SELECT * FROM cached_products ORDER BY name ASC")
    fun observeAllProducts(): Flow<List<CachedProductEntity>>

    @Query("SELECT * FROM cached_products WHERE sku = :code OR barcode = :code LIMIT 1")
    suspend fun findBySkuOrBarcode(code: String): CachedProductEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<CachedProductEntity>)

    @Query("UPDATE cached_products SET stockQuantity = stockQuantity + :delta, syncedAtMillis = :now WHERE productId = :productId")
    suspend fun adjustLocalStock(productId: String, delta: Long, now: Long)

    @Query("DELETE FROM cached_products")
    suspend fun clearAll()
}

@Dao
interface OutboxDao {
    @Query("SELECT * FROM outbox_operations ORDER BY createdAtMillis DESC")
    fun observeAll(): Flow<List<OutboxOperationEntity>>

    @Query("SELECT * FROM outbox_operations WHERE status = 'PENDING' ORDER BY createdAtMillis ASC")
    suspend fun getPending(): List<OutboxOperationEntity>

    @Query("SELECT COUNT(*) FROM outbox_operations WHERE status = 'PENDING'")
    fun observePendingCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(op: OutboxOperationEntity): Long

    @Query("UPDATE outbox_operations SET status = :status, attemptCount = attemptCount + 1, lastError = :error, updatedAtMillis = :now WHERE operationId = :operationId")
    suspend fun updateStatus(operationId: String, status: String, error: String?, now: Long)

    @Query("DELETE FROM outbox_operations WHERE status = 'SYNCED' AND updatedAtMillis < :olderThanMillis")
    suspend fun purgeSyncedOlderThan(olderThanMillis: Long)
}

@Dao
interface LocalSalesDao {
    @Query("SELECT * FROM local_sales_history ORDER BY createdAtMillis DESC")
    fun observeHistory(): Flow<List<LocalSaleEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun recordSaleIfAbsent(sale: LocalSaleEntity): Long

    @Query("UPDATE local_sales_history SET syncStatus = :status WHERE operationId = :operationId")
    suspend fun updateSyncStatus(operationId: String, status: String)
}

@Database(
    entities = [
        CachedProductEntity::class,
        OutboxOperationEntity::class,
        LocalSaleEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class MalikZidiiDatabase : RoomDatabase() {
    abstract fun productCacheDao(): ProductCacheDao
    abstract fun outboxDao(): OutboxDao
    abstract fun localSalesDao(): LocalSalesDao
}
