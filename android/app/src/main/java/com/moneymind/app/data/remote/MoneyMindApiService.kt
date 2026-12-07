package com.moneymind.app.data.remote

import com.moneymind.app.data.model.*
import retrofit2.Response
import retrofit2.http.*

interface MoneyMindApiService {

    @POST("/api/auth/register")
    suspend fun register(@Body body: Map<String, String>): Response<Map<String, Any>>

    @POST("/api/auth/login")
    suspend fun login(@Body body: Map<String, String>): Response<Map<String, Any>>

    @GET("/api/dashboard/summary")
    suspend fun getDashboardSummary(@Query("email") email: String): Response<DashboardSummaryResponse>

    @GET("/api/transactions")
    suspend fun getTransactions(@Query("email") email: String): Response<Map<String, List<TransactionItem>>>

    @POST("/api/transactions")
    suspend fun addTransaction(
        @Query("email") email: String,
        @Body body: Map<String, Any>
    ): Response<Map<String, Any>>

    @DELETE("/api/transactions/{id}")
    suspend fun deleteTransaction(
        @Path("id") id: String,
        @Query("email") email: String
    ): Response<Map<String, Any>>

    @GET("/api/budgets")
    suspend fun getBudgets(@Query("email") email: String): Response<Map<String, List<BudgetItem>>>

    @POST("/api/budgets")
    suspend fun setBudget(
        @Query("email") email: String,
        @Body body: Map<String, Any>
    ): Response<Map<String, Any>>

    @GET("/api/ai/forecast")
    suspend fun getSpendingForecast(@Query("email") email: String): Response<SpendingForecast>

    @GET("/api/ai/anomalies")
    suspend fun getAnomalies(@Query("email") email: String): Response<Map<String, List<AnomalyItem>>>

    @GET("/api/ai/insights")
    suspend fun getAiInsights(@Query("email") email: String): Response<Map<String, Any>>

    @POST("/api/ai/chat")
    suspend fun chatWithAdvisor(
        @Query("email") email: String,
        @Query("user_name") userName: String,
        @Body body: Map<String, String>
    ): Response<Map<String, String>>

    @POST("/api/reports/generate")
    suspend fun generateReport(
        @Query("email") email: String,
        @Query("user_name") userName: String
    ): Response<ReportResponse>

    @POST("/api/notifications/email")
    suspend fun sendEmailNotification(
        @Body body: Map<String, String>
    ): Response<Map<String, Any>>
}
