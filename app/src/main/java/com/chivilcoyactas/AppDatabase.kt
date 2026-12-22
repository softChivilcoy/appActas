package com.chivilcoyactas

import android.content.Context
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.Room
import androidx.room.TypeConverters
import com.chivilcoyactas.TipoVehiculoCheckEntity
import com.chivilcoyactas.TipoRolInvolucradoEntity

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ActaEntity::class,
        PuntoSecuenciaEntity::class,
        EjidoUrbanoEntity::class,
        ActaInfractorEntity::class,
        ActaVehiculoEntity::class,
        ActaFaltasEntity::class,
        ActaMediaEntity::class,
        ActaAlcoholemiaEntity::class,
        ActaBienRetenidoEntity::class,
        ActaSecuestroEntity::class,
        ActaMedidaPreventivaEntity::class,
        ActaTestigoEntity::class,
        ActaProcedimientoEntity::class,
        ActaComercioEntity::class,
        ActaCatastroEntity::class,
        AlcoholimetrosEntity::class,
        CategoriaEntity::class,
        TipoFaltaEntity::class,
        TipoVehiculoEntity::class,
        TipoMarcaEntity::class,
        TipoModeloEntity::class,
        TipoProvinciaEntity::class,
        TipoPartidoEntity::class,
        TipoLocalidadEntity::class,
        TipoCpostalEntity::class,
        TipoActaEntity::class,
        QuincenaEntity::class,
        CheckVehicularEntity::class,
        TipoVehiculoCheckEntity::class,
        TipoRolInvolucradoEntity::class,
        PaisEntity::class,
        DepositoEntity::class,
        InspectorEntity::class,
        CalleEntity::class,
    ],
    version = 34,
    exportSchema = false // Recomendado para proyectos simples
)

@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {

    abstract fun actaDao(): ActaDao
    abstract fun catalogoDao(): CatalogoDao // 👈 Agregamos el acceso al DAO de catálogos

    abstract fun puntoSecuenciaDao(): PuntoSecuenciaDao

    abstract fun ejidoUrbanoDao(): EjidoUrbanoDao
    abstract fun calleDao(): CalleDao

    companion object {
        val MIGRATION_30_31 = object : Migration(30, 31) {
            override fun migrate(db: SupportSQLiteDatabase) {
                try {
                    db.execSQL("ALTER TABLE actas ADD COLUMN lastSyncHash TEXT")
                } catch (e: Exception) {
                }
            }
        }

        // @Volatile asegura que el valor de INSTANCE sea siempre actual para todos los hilos
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            // Si la INSTANCE no es nula, la devolvemos; si es nula, creamos la base de datos
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "chivilcoy_actas_db" // Nombre del archivo .db en el dispositivo
                )
                    .addMigrations(MIGRATION_30_31)
                    .fallbackToDestructiveMigration() // Backup si la migración falla
                    .build()

                INSTANCE = instance
                instance
            }
        }
    }
}