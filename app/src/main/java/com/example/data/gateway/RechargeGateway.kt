package com.example.data.gateway

import com.example.data.model.BbpsBillDetails
import com.example.data.model.GatewayExecutionResult
import com.example.data.model.GatewayMode
import com.example.data.model.OperatorDetection
import com.example.data.model.RechargePlan
import com.example.data.model.ServiceCategory
import com.example.data.model.TxnStatus
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.math.abs

@JsonClass(generateAdapter = true)
data class RemoteBbpsFetchRequest(
    val billerId: String,
    val consumerNumber: String,
    val idempotencyKey: String,
)

@JsonClass(generateAdapter = true)
data class RemoteBbpsFetchResponse(
    val consumerName: String,
    val billNumber: String,
    val billDate: String,
    val dueDate: String,
    val dueAmountPaise: Long,
    val bbpsFetchRefId: String,
)

@JsonClass(generateAdapter = true)
data class RemoteGatewayPayRequest(
    val idempotencyKey: String,
    val serviceCategory: String,
    val operatorName: String,
    val circleOrBoard: String,
    val consumerNumber: String,
    val amountPaise: Long,
    val bbpsFetchRefId: String?,
)

@JsonClass(generateAdapter = true)
data class RemoteGatewayPayResponse(
    val status: String,
    val operatorRefId: String,
    val bbpsRefId: String,
    val failureReason: String? = null,
)

interface OwnerBackendApi {
    @POST("v1/bbps/fetch")
    suspend fun fetchBbpsBill(
        @Header("X-Idempotency-Key") idempotencyKey: String,
        @Body request: RemoteBbpsFetchRequest,
    ): RemoteBbpsFetchResponse

    @POST("v1/payments/execute")
    suspend fun executePayment(
        @Header("X-Idempotency-Key") idempotencyKey: String,
        @Body request: RemoteGatewayPayRequest,
    ): RemoteGatewayPayResponse
}

interface RechargeGateway {
    fun detectOperator(mobileNumber: String): OperatorDetection?
    fun getPlans(category: ServiceCategory, operatorName: String): List<RechargePlan>
    suspend fun fetchBbpsBill(
        category: ServiceCategory,
        billerName: String,
        consumerNumber: String,
        gatewayMode: GatewayMode,
        liveBaseUrl: String,
    ): Result<BbpsBillDetails>

    suspend fun executePayment(
        idempotencyKey: String,
        category: ServiceCategory,
        operatorName: String,
        circleOrBoard: String,
        consumerNumber: String,
        amountPaise: Long,
        bbpsFetchRefId: String?,
        gatewayMode: GatewayMode,
        liveBaseUrl: String,
    ): Result<GatewayExecutionResult>
}

object TelecomCatalog {
    val mobileOperators = listOf("Jio", "Airtel", "Vi", "BSNL")
    val telecomCircles = listOf(
        "Delhi NCR", "Mumbai", "Maharashtra & Goa", "Karnataka",
        "Tamil Nadu", "Uttar Pradesh (E)", "West Bengal", "Gujarat", "Rajasthan"
    )
    val dthOperators = listOf("Tata Play", "Airtel Digital TV", "Dish TV", "d2h", "Sun Direct")
    val fastagIssuers = listOf(
        "NHAI IHMCL FASTag", "ICICI Bank FASTag", "HDFC Bank FASTag",
        "Axis Bank FASTag", "SBI FASTag", "Kotak FASTag"
    )
    val electricityBillers = listOf(
        "BESCOM (Bangalore Electricity)" to "BESCOM000KAR01",
        "MSEDCL (Mahavitaran)" to "MSEDCL000MAH01",
        "Tata Power - Mumbai" to "TATAPWR00MUM01",
        "Adani Electricity Mumbai" to "ADANI000MUM01",
        "BSES Rajdhani Power Ltd" to "BSESR000DEL01",
        "UPPCL (Urban)" to "UPPCLU000UPP01",
        "WBSEDCL (West Bengal)" to "WBSEDCL00WBG01"
    )
    val utilityBillers = listOf(
        "Mahanagar Gas Limited (MGL)" to "MGL000000MUM01",
        "Indraprastha Gas Limited (IGL)" to "IGL000000DEL01",
        "Delhi Jal Board (Water)" to "DJB000000DEL01",
        "Adani Total Gas" to "ATGL00000GUJ01"
    )

    fun detectMobileOperator(number: String): OperatorDetection? {
        val digits = number.filter { it.isDigit() }
        if (digits.length < 4) return null
        val prefix = digits.take(4)
        val op = when {
            prefix.startsWith("981") || prefix.startsWith("991") || prefix.startsWith("971") -> "Airtel"
            prefix.startsWith("701") || prefix.startsWith("880") || prefix.startsWith("931") ||
                prefix.startsWith("620") || prefix.startsWith("798") -> "Jio"
            prefix.startsWith("982") || prefix.startsWith("983") || prefix.startsWith("992") -> "Vi"
            prefix.startsWith("941") || prefix.startsWith("944") || prefix.startsWith("943") -> "BSNL"
            else -> mobileOperators[abs(prefix.hashCode()) % mobileOperators.size]
        }
        val circle = telecomCircles[abs(digits.take(3).hashCode()) % telecomCircles.size]
        return OperatorDetection(
            operatorName = op,
            circle = circle,
            confidenceLabel = "Auto-detected via HLR series $prefix"
        )
    }

    fun getPlansFor(category: ServiceCategory, operator: String): List<RechargePlan> {
        return when (category) {
            ServiceCategory.MOBILE_PREPAID -> listOf(
                RechargePlan("p1", operator, 23_900L, "28 Days", "1.5 GB/day", "Popular", "Unlimited calls + 100 SMS/day"),
                RechargePlan("p2", operator, 29_900L, "28 Days", "2 GB/day", "Popular", "True 5G Unlimited + OTT Lite"),
                RechargePlan("p3", operator, 19_500L, "30 Days", "15 GB Total", "Data", "High-speed data booster pack"),
                RechargePlan("p4", operator, 74_900L, "72 Days", "2 GB/day + 20 GB", "Unlimited", "Unlimited 5G + Free Roaming"),
                RechargePlan("p5", operator, 85_900L, "84 Days", "2 GB/day", "Unlimited", "84-day flagship unlimited pack"),
                RechargePlan("p6", operator, 299_900L, "365 Days", "2.5 GB/day", "Annual", "Full-year priority 5G + Roaming"),
            )
            ServiceCategory.MOBILE_POSTPAID -> listOf(
                RechargePlan("pp1", operator, 39_900L, "Monthly Cycle", "40 GB + Rollover", "Popular", "Individual postpaid monthly plan"),
                RechargePlan("pp2", operator, 59_900L, "Monthly Cycle", "75 GB + 2 Add-ons", "Unlimited", "Family postpaid with OTT bundle"),
                RechargePlan("pp3", operator, 99_900L, "Monthly Cycle", "150 GB + Roaming", "Annual", "Executive postpaid priority"),
            )
            ServiceCategory.DTH -> listOf(
                RechargePlan("d1", operator, 28_500L, "30 Days", "Hindi Value HD", "Popular", "185+ Channels incl. 45 HD"),
                RechargePlan("d2", operator, 44_900L, "30 Days", "Sports & Movies HD", "Unlimited", "260+ Channels + Cricket HD"),
                RechargePlan("d3", operator, 159_900L, "180 Days", "Semi-Annual Value", "Annual", "6-month lock-in HD pack"),
            )
            ServiceCategory.FASTAG -> listOf(
                RechargePlan("f1", operator, 50_000L, "Instant Top-Up", "Highway Pass", "Popular", "Standard NHAI toll wallet load"),
                RechargePlan("f2", operator, 100_000L, "Instant Top-Up", "Frequent Commute", "Popular", "Expressway balance top-up"),
                RechargePlan("f3", operator, 250_000L, "Instant Top-Up", "Fleet Credit", "Unlimited", "Commercial / long-haul top-up"),
            )
            else -> emptyList()
        }
    }
}

class ModularGatewayManager : RechargeGateway {
    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()

    private fun buildRetrofitApi(liveBaseUrl: String): OwnerBackendApi {
        val cleanUrl = liveBaseUrl.trim().let { if (it.endsWith("/")) it else "$it/" }
        require(cleanUrl.startsWith("https://")) {
            "Security Policy Violation: Live Gateway URL must strictly use HTTPS/TLS."
        }
        val logger = HttpLoggingInterceptor().apply { level = HttpLoggingInterceptor.Level.BASIC }
        val client = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .addInterceptor(logger)
            .build()
        return Retrofit.Builder()
            .baseUrl(cleanUrl)
            .client(client)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(OwnerBackendApi::class.java)
    }

    override fun detectOperator(mobileNumber: String): OperatorDetection? =
        TelecomCatalog.detectMobileOperator(mobileNumber)

    override fun getPlans(category: ServiceCategory, operatorName: String): List<RechargePlan> =
        TelecomCatalog.getPlansFor(category, operatorName)

    override suspend fun fetchBbpsBill(
        category: ServiceCategory,
        billerName: String,
        consumerNumber: String,
        gatewayMode: GatewayMode,
        liveBaseUrl: String,
    ): Result<BbpsBillDetails> = withContext(Dispatchers.IO) {
        try {
            val cleanConsumer = consumerNumber.trim()
            require(cleanConsumer.length >= 5) { "Enter a valid consumer / CA number (min 5 characters)." }
            val billerCode = (TelecomCatalog.electricityBillers + TelecomCatalog.utilityBillers)
                .firstOrNull { it.first == billerName }?.second ?: "BBPS000GEN01"

            if (gatewayMode == GatewayMode.LIVE_HTTPS) {
                require(liveBaseUrl.startsWith("https://")) {
                    "Live HTTPS Gateway URL is not configured in Owner Vault."
                }
                val api = buildRetrofitApi(liveBaseUrl)
                val res = api.fetchBbpsBill(
                    idempotencyKey = "FETCH-${UUID.randomUUID().toString().take(8)}",
                    request = RemoteBbpsFetchRequest(billerCode, cleanConsumer, UUID.randomUUID().toString())
                )
                return@withContext Result.success(
                    BbpsBillDetails(
                        billerId = billerCode,
                        billerName = billerName,
                        consumerNumber = cleanConsumer,
                        consumerName = res.consumerName,
                        billNumber = res.billNumber,
                        billDate = res.billDate,
                        dueDate = res.dueDate,
                        dueAmountPaise = res.dueAmountPaise,
                        bbpsFetchRefId = res.bbpsFetchRefId,
                    )
                )
            }

            // Owner Sandbox deterministic BBPS fetch simulation
            delay(450)
            val hash = abs(cleanConsumer.hashCode())
            val names = listOf("Aarav Sharma", "Priya Nair", "Rohan Kulkarni", "Meera Iyer", "Vikram Malhotra")
            val amountRupees = 480L + (hash % 3200L)
            val fetchRef = "BP${System.currentTimeMillis().toString().takeLast(6)}${cleanConsumer.takeLast(4).uppercase()}"
            Result.success(
                BbpsBillDetails(
                    billerId = billerCode,
                    billerName = billerName,
                    consumerNumber = cleanConsumer,
                    consumerName = names[hash % names.size],
                    billNumber = "INV-${2026}-${1000 + (hash % 8999)}",
                    billDate = "01 Dec 2026",
                    dueDate = "22 Dec 2026",
                    dueAmountPaise = amountRupees * 100L,
                    bbpsFetchRefId = fetchRef,
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun executePayment(
        idempotencyKey: String,
        category: ServiceCategory,
        operatorName: String,
        circleOrBoard: String,
        consumerNumber: String,
        amountPaise: Long,
        bbpsFetchRefId: String?,
        gatewayMode: GatewayMode,
        liveBaseUrl: String,
    ): Result<GatewayExecutionResult> = withContext(Dispatchers.IO) {
        try {
            if (gatewayMode == GatewayMode.LIVE_HTTPS) {
                require(liveBaseUrl.startsWith("https://")) {
                    "Live HTTPS Gateway URL missing or insecure. Configure https:// endpoint in Owner Vault."
                }
                val api = buildRetrofitApi(liveBaseUrl)
                val res = api.executePayment(
                    idempotencyKey = idempotencyKey,
                    request = RemoteGatewayPayRequest(
                        idempotencyKey = idempotencyKey,
                        serviceCategory = category.name,
                        operatorName = operatorName,
                        circleOrBoard = circleOrBoard,
                        consumerNumber = consumerNumber,
                        amountPaise = amountPaise,
                        bbpsFetchRefId = bbpsFetchRefId,
                    )
                )
                return@withContext Result.success(
                    GatewayExecutionResult(
                        status = TxnStatus.safeFrom(res.status),
                        operatorRefId = res.operatorRefId,
                        bbpsRefId = res.bbpsRefId,
                        failureReason = res.failureReason,
                    )
                )
            }

            // Owner Sandbox gateway execution: deterministic failure trigger if consumer ends in "0000" to test atomic refund workflow!
            delay(650)
            val isSimulatedFailure = consumerNumber.endsWith("0000")
            val opRef = "OP${System.currentTimeMillis().toString().takeLast(8)}"
            val bbpsRef = bbpsFetchRefId ?: if (category == ServiceCategory.ELECTRICITY_BBPS || category == ServiceCategory.UTILITY_BILL) {
                "BBPS${UUID.randomUUID().toString().take(8).uppercase()}"
            } else {
                ""
            }
            if (isSimulatedFailure) {
                Result.success(
                    GatewayExecutionResult(
                        status = TxnStatus.FAILED,
                        operatorRefId = opRef,
                        bbpsRefId = bbpsRef,
                        failureReason = "Sandbox upstream timeout test (numbers ending in 0000 trigger failure for refund testing)"
                    )
                )
            } else {
                Result.success(
                    GatewayExecutionResult(
                        status = TxnStatus.SUCCESS,
                        operatorRefId = opRef,
                        bbpsRefId = bbpsRef,
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
