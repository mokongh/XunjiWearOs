package com.xunji.wear

import android.app.Application
import com.xunji.wear.core.feedback.RestAlertFeedback
import com.xunji.wear.core.security.ApiKeyStore
import com.xunji.wear.data.local.XunjiDatabase
import com.xunji.wear.data.remote.XunjiApiService
import com.xunji.wear.data.repository.XunjiRepository
import com.xunji.wear.service.HealthMetricsManager
import com.xunji.wear.service.WorkoutSessionController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit

class AppContainer(application: Application) {

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    val apiKeyStore = ApiKeyStore(application)
    val feedback = RestAlertFeedback(application)

    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    private val retrofit = Retrofit.Builder()
        .baseUrl(XunjiApiService.BASE_URL)
        .client(okHttpClient)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()

    val apiService: XunjiApiService = retrofit.create(XunjiApiService::class.java)

    val database: XunjiDatabase = XunjiDatabase.build(application)

    val repository = XunjiRepository(
        context = application,
        apiService = apiService,
        planDao = database.cachedPlanDao(),
        sessionDao = database.workoutSessionDao(),
        apiKeyStore = apiKeyStore,
        json = json
    )

    val healthMetricsManager = HealthMetricsManager(application)

    val workoutController = WorkoutSessionController(
        context = application,
        repository = repository,
        apiKeyStore = apiKeyStore,
        healthMetricsManager = healthMetricsManager,
        feedback = feedback,
        scope = appScope
    )
}

class XunjiWearApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.appScope.launch {
            container.apiKeyStore.seedDebugKeysIfNeeded()
            container.repository.resyncPendingSessions()
            container.repository.refreshPlans(force = false)
        }
    }
}
