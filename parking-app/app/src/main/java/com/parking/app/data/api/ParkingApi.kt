package com.parking.app.data.api

import com.parking.app.data.models.*
import retrofit2.Response
import retrofit2.http.*

interface ParkingApi {

    @POST("auth/register")
    suspend fun register(@Body request: RegisterRequest): Response<AuthResponse>

    @POST("auth/login")
    suspend fun login(@Body request: LoginRequest): Response<AuthResponse>

    @GET("lots")
    suspend fun getLots(): Response<List<ParkingLot>>

    @GET("lots/{lotId}/spots")
    suspend fun getSpots(@Path("lotId") lotId: Long): Response<List<ParkingSpot>>

    @POST("spots/reserve")
    suspend fun reserveSpot(@Body request: ReserveRequest): Response<Reservation>

    @PUT("reservations/{id}/cancel")
    suspend fun cancelReservation(@Path("id") reservationId: Long): Response<CancelResponse>

    @GET("reservations")
    suspend fun getMyReservations(): Response<List<Reservation>>

    @GET("reservations/stats")
    suspend fun getStats(): Response<StatsResponse>

    @POST("sensors/{spotId}/state")
    suspend fun reportSensor(
        @Path("spotId") spotId: Long,
        @Body report: SensorReport
    ): Response<ParkingSpot>

    @GET("auth/me")
    suspend fun getProfile(): Response<User>
}
