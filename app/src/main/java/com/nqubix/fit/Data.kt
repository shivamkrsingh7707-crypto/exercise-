package com.nqubix.fit

import android.content.Context
import android.content.res.Configuration
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.runBlocking
import java.util.Locale

@Entity
data class Exercise(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String, val isReps: Boolean, val amount: Int,
    val sets: Int, val rest: Int, val pos: Int
)

@Dao
interface ExerciseDao {
    @Query("SELECT * FROM Exercise ORDER BY pos, id") fun all(): Flow<List<Exercise>>
    @Upsert suspend fun save(items: List<Exercise>)
    @Delete suspend fun delete(e: Exercise)
}

@Database(entities = [Exercise::class], version = 1, exportSchema = false)
abstract class Db : RoomDatabase() {
    abstract fun dao(): ExerciseDao
    companion object {
        @Volatile private var instance: Db? = null
        fun get(c: Context) = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(c.applicationContext, Db::class.java, "fit.db").build().also { instance = it }
        }
    }
}

val Context.store by preferencesDataStore("settings")
object Keys {
    val lang = stringPreferencesKey("lang")
    val cool = booleanPreferencesKey("cool")
    val on = booleanPreferencesKey("on")
    val time = intPreferencesKey("time")
    val days = stringSetPreferencesKey("days")
}
fun Context.prefs(): Preferences = runBlocking { store.data.first() }
fun Context.localized(): Context {
    val config = Configuration(resources.configuration)
    config.setLocale(Locale.forLanguageTag(prefs()[Keys.lang] ?: "en"))
    return createConfigurationContext(config)
}
