package com.kanz.di

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.kanz.BuildSettings
import com.kanz.data.*
import com.kanz.domain.*
import com.kanz.platform.defaultServerUrl
import com.kanz.platform.isDebugBuild
import com.kanz.platform.platformModule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.core.context.startKoin
import org.koin.core.module.dsl.bind
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.KoinAppDeclaration
import org.koin.dsl.bind
import org.koin.dsl.module

val dataModule = module {
    single { CoroutineScope(SupervisorJob() + Dispatchers.Default) }
    single { get<androidx.room.RoomDatabase.Builder<SnapshotDatabase>>().setDriver(BundledSQLiteDriver()).setQueryCoroutineContext(Dispatchers.Default).build() }
    single { get<SnapshotDatabase>().snapshots() }
    singleOf(::SnapshotStore)
    singleOf(::TokenStore)
    singleOf(::Feeds)
    singleOf(::LocalSettings) { bind<SettingsRepository>() }
    single {
        val url = BuildSettings.SERVER_URL.ifEmpty { defaultServerUrl }
        // Release builds only ever talk HTTPS.
        check(isDebugBuild || url.startsWith("https://")) { "Release builds need -Pkanz.url=https://..." }
        val settings = get<SettingsRepository>()
        ApiClient(get(), url, get(), get()) { settings.settings.value.language }
    }
    single { SessionManager(get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) } bind SessionRepository::class
    single { ProfilePhotos(get(), get(), get(), get(), get(), get()) } bind PhotoRepository::class
    singleOf(::RemoteAccountRepository) { bind<AccountRepository>() }
    singleOf(::RemoteTransferRepository) { bind<TransferRepository>() }
    singleOf(::RemoteCardRepository) { bind<CardRepository>() }
    singleOf(::RemoteBillRepository) { bind<BillRepository>() }
    singleOf(::RemotePlanningRepository) { bind<PlanningRepository>() }
    singleOf(::RemoteNoticeRepository) { bind<NoticeRepository>() }
}

fun startKanz(extra: KoinAppDeclaration = {}) { startKoin { extra(); modules(platformModule(), dataModule, viewModelModule) } }
