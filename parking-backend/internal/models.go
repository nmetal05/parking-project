package internal

import "time"

type User struct {
	ID           int64  `json:"id"`
	Email        string `json:"email"`
	PasswordHash string `json:"-"`
	Name         string `json:"name"`
	CreatedAt    string `json:"created_at"`
}

type ParkingLot struct {
	ID   int64   `json:"id"`
	Name string  `json:"name"`
	Lat  float64 `json:"lat"`
	Lng  float64 `json:"lng"`
}

type LotWithOccupancy struct {
	ParkingLot
	Total       int     `json:"total"`
	Occupied    int     `json:"occupied"`
	Available   int     `json:"available"`
	OccupiedPct float64 `json:"occupied_pct"` // 0..100
}

type ParkingSpot struct {
	ID    int64  `json:"id"`
	LotID int64  `json:"lot_id"`
	Label string `json:"label"`
	State string `json:"state"`
}

type Reservation struct {
	ID        int64  `json:"id"`
	SpotID    int64  `json:"spot_id"`
	UserID    int64  `json:"user_id"`
	StartTime string `json:"start_time"`
	EndTime   string `json:"end_time"`
	Status    string `json:"status"`
	SpotLabel string `json:"spot_label"`
	LotName   string `json:"lot_name"`
}

type StatsResponse struct {
	TotalReservations  int     `json:"total_reservations"`
	ActiveReservations int     `json:"active_reservations"`
	CompletedReservations int  `json:"completed_reservations"`
	CancelledReservations int `json:"cancelled_reservations"`
	TotalMinutesParked  int    `json:"total_minutes_parked"`
}

type SensorEvent struct {
	ID         int64  `json:"id"`
	SpotID     int64  `json:"spot_id"`
	LightValue int    `json:"light_value"`
	State      string `json:"state"`
	CreatedAt  string `json:"created_at"`
}

type SpotWithSensor struct {
	ParkingSpot
	LastLightValue *int    `json:"last_light_value,omitempty"`
	LastEventTime  *string `json:"last_event_time,omitempty"`
}

type RegisterRequest struct {
	Email    string `json:"email"`
	Password string `json:"password"`
	Name     string `json:"name"`
}

type LoginRequest struct {
	Email    string `json:"email"`
	Password string `json:"password"`
}

type AuthResponse struct {
	Token string `json:"token"`
	User  User   `json:"user"`
}

type SensorReport struct {
	LightValue int `json:"light_value"`
}

type ReserveRequest struct {
	SpotID int64 `json:"spot_id"`
}

type ErrorResponse struct {
	Error string `json:"error"`
}

func NowISO() string {
	return time.Now().UTC().Format(time.RFC3339)
}
