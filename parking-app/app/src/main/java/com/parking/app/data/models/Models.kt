package com.parking.app.data.models

import com.google.gson.annotations.SerializedName

data class User(
    val id: Long,
    val email: String,
    val name: String,
    @SerializedName("created_at") val createdAt: String
)

data class ParkingLot(
    val id: Long,
    val name: String,
    val lat: Double,
    val lng: Double,
    val total: Int = 0,
    val occupied: Int = 0,
    val available: Int = 0,
    val occupied_pct: Double = 0.0
)

data class ParkingSpot(
    val id: Long,
    @SerializedName("lot_id") val lotId: Long,
    val label: String,
    val state: String,
    @SerializedName("last_light_value") val lastLightValue: Int? = null,
    @SerializedName("last_event_time") val lastEventTime: String? = null
)

data class Reservation(
    val id: Long,
    @SerializedName("spot_id") val spotId: Long,
    @SerializedName("user_id") val userId: Long,
    @SerializedName("start_time") val startTime: String,
    @SerializedName("end_time") val endTime: String,
    val status: String,
    @SerializedName("spot_label") val spotLabel: String = "",
    @SerializedName("lot_name") val lotName: String = ""
)

data class StatsResponse(
    @SerializedName("total_reservations") val totalReservations: Int,
    @SerializedName("active_reservations") val activeReservations: Int,
    @SerializedName("completed_reservations") val completedReservations: Int,
    @SerializedName("cancelled_reservations") val cancelledReservations: Int,
    @SerializedName("total_minutes_parked") val totalMinutesParked: Int
)

data class AuthResponse(
    val token: String,
    val user: User
)

data class LoginRequest(
    val email: String,
    val password: String
)

data class RegisterRequest(
    val email: String,
    val password: String,
    val name: String
)

data class ReserveRequest(
    @SerializedName("spot_id") val spotId: Long
)

data class SensorReport(
    @SerializedName("light_value") val lightValue: Int
)

data class ErrorResponse(
    val error: String
)

data class CancelResponse(
    val status: String
)
