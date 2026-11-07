import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

// local.properties không đưa lên Git; chỉ chứa cấu hình máy và khóa CÔNG KHAI (publishable).
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.example.nutrisnap"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.nutrisnap"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Địa chỉ backend (không phải khóa bí mật). App không chứa secret Supabase / Gemini nào; chỉ có publishable key bên dưới.
        buildConfigField("String", "BASE_URL", "\"https://nutrisnap-api-7oc3.onrender.com/\"")

        // GĐ9B: xác thực TOTP của admin gọi thẳng Supabase Auth bằng publishable key (khóa CÔNG KHAI).
        // Đặt trong local.properties (Git bỏ qua): nutrisnap.supabaseUrl, nutrisnap.supabasePublishableKey.
        // Không bao giờ đặt secret/service_role key ở đây.
        val supabaseUrl = localProps.getProperty("nutrisnap.supabaseUrl", "https://rlxveokuxybxexhglyto.supabase.co")
        val publishableKey = localProps.getProperty("nutrisnap.supabasePublishableKey", "")
        require(!publishableKey.startsWith("sb_secret_")) { "Không được đưa secret key vào app" }
        buildConfigField("String", "SUPABASE_URL", "\"$supabaseUrl\"")
        buildConfigField("String", "SUPABASE_PUBLISHABLE_KEY", "\"$publishableKey\"")
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        debug {
            // Chỉ dùng khi thử backend trên máy qua adb reverse; bản release luôn dùng Render.
            val testBackend = providers.gradleProperty("nutrisnapDebugBaseUrl").orNull
            if (testBackend != null) {
                require(testBackend == "http://127.0.0.1:8000/") {
                    "Backend thử chỉ được dùng địa chỉ loopback đã quy định"
                }
                buildConfigField("String", "BASE_URL", "\"$testBackend\"")
                // Backend thử nối Supabase test nên TOTP cũng phải gọi đúng project đó, không trộn với production.
                val testSupabase = providers.gradleProperty("nutrisnapDebugSupabaseUrl").orNull
                val testKey = providers.gradleProperty("nutrisnapDebugSupabasePublishableKey").orNull
                require(testSupabase != null && testKey != null) {
                    "Backend thử cần nutrisnapDebugSupabaseUrl và nutrisnapDebugSupabasePublishableKey của project test"
                }
                require(Regex("https://[a-z0-9]+\\.supabase\\.co").matches(testSupabase)
                        && testSupabase != "https://rlxveokuxybxexhglyto.supabase.co") {
                    "Supabase thử phải là project test, không phải production"
                }
                require(testKey.startsWith("sb_publishable_")) { "Chỉ nhận publishable key" }
                buildConfigField("String", "SUPABASE_URL", "\"$testSupabase\"")
                buildConfigField("String", "SUPABASE_PUBLISHABLE_KEY", "\"$testKey\"")
            }
        }
        release {
            optimization {
                enable = false
            }
        }
    }
    compileOptions {
        // java.time (LocalDate, ZonedDateTime...) chỉ có sẵn từ Android 8 (API 26); minSdk 24 cần desugaring
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(libs.activity.ktx)
    implementation(libs.appcompat)
    implementation(libs.constraintlayout)
    implementation(libs.material)
    implementation(libs.recyclerview)
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.lifecycle.livedata)
    implementation(libs.lifecycle.viewmodel.savedstate)
    implementation(libs.retrofit)
    implementation(libs.retrofit.gson)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)
    implementation(libs.gson)
    implementation(libs.work.runtime)     // nhắc nhở cục bộ (U19)
    implementation(libs.glide)            // hiển thị ảnh bữa ăn (signed URL)
    implementation(libs.exifinterface)    // đọc hướng xoay EXIF của ảnh
    implementation(libs.swiperefreshlayout)   // kéo để làm mới (trang chủ, nhật ký)
    implementation(libs.mpandroidchart)       // biểu đồ (GĐ7): cột calo / nước, tròn macro, đường cân nặng
    implementation(libs.camera.camera2)       // khung chụp trực tiếp trong tab Hôm nay (Phần 1)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    coreLibraryDesugaring(libs.desugar.jdk.libs)
    testImplementation(libs.junit)
    testImplementation(libs.core.testing)     // InstantTaskExecutorRule: test LiveData của ViewModel
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.ext.junit)
}
