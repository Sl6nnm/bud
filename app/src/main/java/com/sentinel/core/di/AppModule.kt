package com.sentinel.core.di

import android.content.Context
import androidx.room.Room
import com.sentinel.core.common.AppDispatchers
import com.sentinel.core.database.fts.IntelIndexDao
import com.sentinel.core.database.fts.SentinelDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    @Singleton
    fun provideDispatchers(): AppDispatchers = object : AppDispatchers {
        override val main: CoroutineDispatcher = Dispatchers.Main
        override val io: CoroutineDispatcher = Dispatchers.IO
        override val default: CoroutineDispatcher = Dispatchers.Default
    }

    @Provides
    @Singleton
    fun provideDb(@ApplicationContext ctx: Context): SentinelDatabase =
        Room.databaseBuilder(ctx, SentinelDatabase::class.java, "sentinel.db").build()

    @Provides
    fun provideDao(db: SentinelDatabase): IntelIndexDao = db.intelIndexDao()

    @Provides
    @Singleton
    fun provideOkHttp(): OkHttpClient =
        OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).build()
}
