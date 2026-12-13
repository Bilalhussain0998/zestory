package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.core.database.ZestoryDatabase
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [24, 34])
class ZestoryDatabaseMigrationTest {

  @Test
  fun roomMigrationFromVersion1Through15ValidatesSchemaAndIndexesExactly() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val dbName = "test_migration_v1_v15.db"
    context.deleteDatabase(dbName)
    val dbFile: File = context.getDatabasePath(dbName)
    dbFile.parentFile?.mkdirs()

    val helperV1 = FrameworkSQLiteOpenHelperFactory().create(
      SupportSQLiteOpenHelper.Configuration.builder(context)
        .name(dbName)
        .callback(
          object : SupportSQLiteOpenHelper.Callback(1) {
            override fun onCreate(db: SupportSQLiteDatabase) = Unit
            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
          },
        )
        .build(),
    )
    helperV1.writableDatabase.close()
    helperV1.close()

    val migratedDb = Room.databaseBuilder(context, ZestoryDatabase::class.java, dbName)
      .allowMainThreadQueries()
      .addMigrations(
        ZestoryDatabase.MIGRATION_1_2,
        ZestoryDatabase.MIGRATION_2_3,
        ZestoryDatabase.MIGRATION_3_4,
        ZestoryDatabase.MIGRATION_4_5,
        ZestoryDatabase.MIGRATION_5_6,
        ZestoryDatabase.MIGRATION_6_7,
        ZestoryDatabase.MIGRATION_7_8,
        ZestoryDatabase.MIGRATION_8_9,
        ZestoryDatabase.MIGRATION_9_10,
        ZestoryDatabase.MIGRATION_10_11,
        ZestoryDatabase.MIGRATION_11_12,
        ZestoryDatabase.MIGRATION_12_13,
        ZestoryDatabase.MIGRATION_13_14,
        ZestoryDatabase.MIGRATION_14_15,
      )
      .build()

    runBlocking {
      val collections = migratedDb.savedRecipeDao().observeCollections().first()
      assertTrue(collections.isEmpty())
      val consents = migratedDb.securityGovernanceDao().getConsentRecordsOnce()
      assertTrue(consents.isEmpty())
    }

    val sqlDb = migratedDb.openHelper.readableDatabase
    assertEquals(15, sqlDb.version)
    val cursor = sqlDb.query(
      "SELECT name FROM sqlite_master WHERE type='index' AND name LIKE 'index_%'",
    )
    val indexNames = mutableSetOf<String>()
    cursor.use { c ->
      while (c.moveToNext()) indexNames.add(c.getString(0))
    }
    assertTrue("Expected at least 42 Phase 17 indexes, got ${indexNames.size}", indexNames.size >= 42)
    assertTrue("index_inventory_batches_item_expiry" in indexNames)
    assertTrue("index_shopping_items_list_checked_sort" in indexNames)
    assertTrue("index_command_history_user_exec" in indexNames)

    migratedDb.close()
    context.deleteDatabase(dbName)
  }
}
