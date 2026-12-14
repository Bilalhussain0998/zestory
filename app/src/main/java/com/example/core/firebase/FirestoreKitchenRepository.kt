package com.example.core.firebase

import android.content.Context
import androidx.annotation.Keep
import com.example.R
import com.example.core.model.InventoryItem
import com.example.core.model.Recipe
import com.google.firebase.FirebaseApp
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.ServerTimestamp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

@Keep
@IgnoreExtraProperties
data class UserProfileFirestoreDto(
  val uid: String = "",
  val displayName: String = "",
  val email: String? = null,
  val allergies: List<String> = emptyList(),
  val strictDietaryTags: List<String> = emptyList(),
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class CloudRecipeFirestoreDto(
  val userId: String = "",
  val title: String = "",
  val subtitle: String? = null,
  val cuisine: String? = null,
  val mealType: String? = null,
  val cookMinutes: Int = 15,
  val prepMinutes: Int = 10,
  val defaultServings: Int = 2,
  val aiGenerated: Boolean = false,
  val threeDModelAssetRef: String? = null,
  val ingredientsSummary: String? = null,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class PantryItemFirestoreDto(
  val userId: String = "",
  val name: String = "",
  val storageLocation: String = "Pantry",
  val quantityLabel: String? = null,
  val freshnessLabel: String? = null,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

data class SyncedCloudRecipeSummary(
  val id: String,
  val title: String,
  val cuisine: String,
  val aiGenerated: Boolean,
  val threeDModelAssetRef: String?,
  val updatedAtMillis: Long,
)

data class SyncedPantrySummary(
  val id: String,
  val name: String,
  val storageLocation: String,
  val quantityLabel: String,
  val updatedAtMillis: Long,
)

sealed interface FirestoreStreamState<out T> {
  data object Loading : FirestoreStreamState<Nothing>
  data class Success<T>(val data: T) : FirestoreStreamState<T>
  data class Error(val message: String) : FirestoreStreamState<Nothing>
}

class FirestoreKitchenRepository(
  private val appContext: Context,
  private val injectedAuth: FirebaseAuth? = null,
) {
  private val auth: FirebaseAuth? by lazy {
    injectedAuth ?: runCatching {
      if (FirebaseApp.getApps(appContext).isEmpty()) {
        FirebaseApp.initializeApp(appContext)
      }
      FirebaseAuth.getInstance()
    }.getOrNull()
  }

  private val db: FirebaseFirestore by lazy {
    val dbId = appContext.getString(R.string.firestore_database_id).trim()
    FirebaseFirestore.getInstance(dbId)
  }

  private fun requireUserId(): String =
    auth?.currentUser?.uid?.takeIf { it.isNotBlank() }
      ?: throw IllegalStateException("Google Sign-In required before accessing cloud Firestore.")

  fun observeRecipes(uid: String): Flow<FirestoreStreamState<List<SyncedCloudRecipeSummary>>> {
    val path = "users/$uid/recipes"
    return callbackFlow {
      if (auth?.currentUser?.uid != uid) {
        close()
        return@callbackFlow
      }
      val registration = db.collection("users")
        .document(uid)
        .collection("recipes")
        .orderBy("updatedAt", Query.Direction.DESCENDING)
        .limit(100)
        .addSnapshotListener { snapshot, error ->
          if (error != null) {
            handleFirestoreError(error, OperationType.LIST, path)
            trySend(FirestoreStreamState.Error(error.toFriendlyFirestoreMessage()))
            return@addSnapshotListener
          }
          val items = snapshot?.documents?.mapNotNull { doc ->
            val dto = doc.toObject(CloudRecipeFirestoreDto::class.java) ?: return@mapNotNull null
            val ts = doc.getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            SyncedCloudRecipeSummary(
              id = doc.id,
              title = dto.title,
              cuisine = dto.cuisine ?: "Global",
              aiGenerated = dto.aiGenerated,
              threeDModelAssetRef = dto.threeDModelAssetRef,
              updatedAtMillis = ts?.toDate()?.time ?: System.currentTimeMillis(),
            )
          } ?: emptyList()
          trySend(FirestoreStreamState.Success(items))
        }
      awaitClose { registration.remove() }
    }.catch { err ->
      if (err is CancellationException) throw err
      handleFirestoreError(err, OperationType.LIST, path)
      emit(FirestoreStreamState.Error(err.toFriendlyFirestoreMessage()))
    }
  }

  fun observePantry(uid: String): Flow<FirestoreStreamState<List<SyncedPantrySummary>>> {
    val path = "users/$uid/pantry"
    return callbackFlow {
      if (auth?.currentUser?.uid != uid) {
        close()
        return@callbackFlow
      }
      val registration = db.collection("users")
        .document(uid)
        .collection("pantry")
        .orderBy("updatedAt", Query.Direction.DESCENDING)
        .limit(150)
        .addSnapshotListener { snapshot, error ->
          if (error != null) {
            handleFirestoreError(error, OperationType.LIST, path)
            trySend(FirestoreStreamState.Error(error.toFriendlyFirestoreMessage()))
            return@addSnapshotListener
          }
          val items = snapshot?.documents?.mapNotNull { doc ->
            val dto = doc.toObject(PantryItemFirestoreDto::class.java) ?: return@mapNotNull null
            val ts = doc.getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            SyncedPantrySummary(
              id = doc.id,
              name = dto.name,
              storageLocation = dto.storageLocation,
              quantityLabel = dto.quantityLabel ?: "",
              updatedAtMillis = ts?.toDate()?.time ?: System.currentTimeMillis(),
            )
          } ?: emptyList()
          trySend(FirestoreStreamState.Success(items))
        }
      awaitClose { registration.remove() }
    }.catch { err ->
      if (err is CancellationException) throw err
      handleFirestoreError(err, OperationType.LIST, path)
      emit(FirestoreStreamState.Error(err.toFriendlyFirestoreMessage()))
    }
  }

  fun observeUserProfile(uid: String): Flow<FirestoreStreamState<UserProfileFirestoreDto?>> {
    val path = "users/$uid"
    return callbackFlow {
      if (auth?.currentUser?.uid != uid) {
        close()
        return@callbackFlow
      }
      val registration = db.collection("users")
        .document(uid)
        .addSnapshotListener { snapshot, error ->
          if (error != null) {
            handleFirestoreError(error, OperationType.GET, path)
            trySend(FirestoreStreamState.Error(error.toFriendlyFirestoreMessage()))
            return@addSnapshotListener
          }
          val dto = snapshot?.toObject(UserProfileFirestoreDto::class.java)
          trySend(FirestoreStreamState.Success(dto))
        }
      awaitClose { registration.remove() }
    }.catch { err ->
      if (err is CancellationException) throw err
      handleFirestoreError(err, OperationType.GET, path)
      emit(FirestoreStreamState.Error(err.toFriendlyFirestoreMessage()))
    }
  }

  suspend fun upsertUserProfile(
    user: FirebaseUser,
    allergies: List<String>,
    strictDietaryTags: List<String>,
  ): Result<Unit> {
    val uid = runCatching { requireUserId() }.getOrElse { return Result.failure(it) }
    if (uid != user.uid) return Result.failure(SecurityException("UID mismatch"))
    val path = "users/$uid"
    return try {
      val docRef = db.collection("users").document(uid)
      val snap = docRef.get().await()
      val cleanName = (user.displayName ?: user.email?.substringBefore("@") ?: "Chef").trim().take(100).ifBlank { "Chef" }
      val cleanEmail = user.email?.trim()?.take(200)
      val cleanAllergies = allergies.take(30)
      val cleanTags = strictDietaryTags.take(30)

      if (snap.exists()) {
        val updateMap = buildMap<String, Any?> {
          put("uid", uid)
          put("displayName", cleanName)
          if (cleanEmail != null) put("email", cleanEmail)
          put("allergies", cleanAllergies)
          put("strictDietaryTags", cleanTags)
          put("updatedAt", FieldValue.serverTimestamp())
        }
        docRef.update(updateMap).await()
      } else {
        val createMap = buildMap<String, Any?> {
          put("uid", uid)
          put("displayName", cleanName)
          if (cleanEmail != null) put("email", cleanEmail)
          put("allergies", cleanAllergies)
          put("strictDietaryTags", cleanTags)
          put("createdAt", FieldValue.serverTimestamp())
          put("updatedAt", FieldValue.serverTimestamp())
        }
        docRef.set(createMap).await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  suspend fun syncRecipe(recipe: Recipe): Result<Unit> {
    val uid = runCatching { requireUserId() }.getOrElse { return Result.failure(it) }
    val cleanDocId = recipe.id.replace("/", "_").ifBlank { "rec_${System.currentTimeMillis()}" }
    val path = "users/$uid/recipes/$cleanDocId"
    return try {
      val docRef = db.collection("users").document(uid).collection("recipes").document(cleanDocId)
      val snap = docRef.get().await()
      val cleanTitle = recipe.title.trim().take(160).ifBlank { "Zestory Recipe" }
      val summary = recipe.ingredients.joinToString(", ") { it.name }.take(2000)

      val payload = buildMap<String, Any?> {
        put("userId", uid)
        put("title", cleanTitle)
        if (recipe.subtitle.isNotBlank()) put("subtitle", recipe.subtitle.take(500))
        if (recipe.cuisine.isNotBlank()) put("cuisine", recipe.cuisine.take(80))
        put("mealType", recipe.mealType.name.take(40))
        put("cookMinutes", recipe.cookMinutes.coerceIn(0, 1440))
        put("prepMinutes", recipe.prepMinutes.coerceIn(0, 1440))
        put("defaultServings", recipe.defaultServings.coerceIn(1, 50))
        put("aiGenerated", recipe.isAiGenerated)
        recipe.threeDModelAssetRef?.takeIf { it.isNotBlank() }?.let { put("threeDModelAssetRef", it.take(200)) }
        if (summary.isNotBlank()) put("ingredientsSummary", summary)
        put("updatedAt", FieldValue.serverTimestamp())
        if (!snap.exists()) {
          put("createdAt", FieldValue.serverTimestamp())
        }
      }

      if (snap.exists()) {
        docRef.update(payload).await()
      } else {
        docRef.set(payload).await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  suspend fun syncPantryItem(item: InventoryItem): Result<Unit> {
    val uid = runCatching { requireUserId() }.getOrElse { return Result.failure(it) }
    val cleanDocId = item.id.replace("/", "_").ifBlank { "item_${System.currentTimeMillis()}" }
    val path = "users/$uid/pantry/$cleanDocId"
    return try {
      val docRef = db.collection("users").document(uid).collection("pantry").document(cleanDocId)
      val snap = docRef.get().await()
      val firstBatch = item.activeBatches.firstOrNull()
      val qtySummary = firstBatch?.quantity?.let { q ->
        val unitText = firstBatch.unit.trim()
        if (unitText.isNotEmpty()) "$q $unitText" else "$q"
      }.orEmpty()
      val storageLabel = item.primaryStorageId
        .removePrefix("loc_")
        .replace('_', ' ')
        .trim()
        .replaceFirstChar { it.uppercase() }
        .ifBlank { "Pantry" }
      val freshnessSummary = firstBatch?.freshnessStatus?.name ?: item.category.label

      val payload = buildMap<String, Any?> {
        put("userId", uid)
        put("name", item.displayName.trim().take(120).ifBlank { "Ingredient" })
        put("storageLocation", storageLabel.take(60))
        if (qtySummary.isNotBlank()) put("quantityLabel", qtySummary.take(80))
        if (freshnessSummary.isNotBlank()) put("freshnessLabel", freshnessSummary.take(80))
        put("updatedAt", FieldValue.serverTimestamp())
        if (!snap.exists()) {
          put("createdAt", FieldValue.serverTimestamp())
        }
      }
      if (snap.exists()) {
        docRef.update(payload).await()
      } else {
        docRef.set(payload).await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }
}
