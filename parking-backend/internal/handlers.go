package internal

import (
	"database/sql"
	"encoding/json"
	"net/http"
	"strconv"
	"strings"

	"github.com/go-chi/chi/v5"
)

func writeJSON(w http.ResponseWriter, status int, v interface{}) {
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(status)
	json.NewEncoder(w).Encode(v)
}

func RegisterHandler(db *sql.DB) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		var req RegisterRequest
		if err := json.NewDecoder(r.Body).Decode(&req); err != nil {
			writeJSON(w, http.StatusBadRequest, ErrorResponse{Error: "invalid request body"})
			return
		}
		req.Email = strings.TrimSpace(req.Email)
		req.Password = strings.TrimSpace(req.Password)
		req.Name = strings.TrimSpace(req.Name)
		if req.Email == "" || req.Password == "" || req.Name == "" {
			writeJSON(w, http.StatusBadRequest, ErrorResponse{Error: "email, password, and name are required"})
			return
		}

		hash, err := HashPassword(req.Password)
		if err != nil {
			writeJSON(w, http.StatusInternalServerError, ErrorResponse{Error: "failed to process password"})
			return
		}

		res, err := db.Exec(
			"INSERT INTO users (email, password_hash, name) VALUES (?, ?, ?)",
			req.Email, hash, req.Name,
		)
		if err != nil {
			writeJSON(w, http.StatusConflict, ErrorResponse{Error: "email already registered"})
			return
		}

		userID, _ := res.LastInsertId()
		user := User{ID: userID, Email: req.Email, Name: req.Name, CreatedAt: NowISO()}

		token, err := GenerateToken(userID, 	JWTSecret)
		if err != nil {
			writeJSON(w, http.StatusInternalServerError, ErrorResponse{Error: "failed to generate token"})
			return
		}

		user.PasswordHash = ""
		writeJSON(w, http.StatusCreated, AuthResponse{Token: token, User: user})
	}
}

func LoginHandler(db *sql.DB) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		var req LoginRequest
		if err := json.NewDecoder(r.Body).Decode(&req); err != nil {
			writeJSON(w, http.StatusBadRequest, ErrorResponse{Error: "invalid request body"})
			return
		}
		req.Email = strings.TrimSpace(req.Email)
		req.Password = strings.TrimSpace(req.Password)

		var user User
		err := db.QueryRow(
			"SELECT id, email, password_hash, name, created_at FROM users WHERE email = ?",
			req.Email,
		).Scan(&user.ID, &user.Email, &user.PasswordHash, &user.Name, &user.CreatedAt)
		if err != nil {
			writeJSON(w, http.StatusUnauthorized, ErrorResponse{Error: "invalid email or password"})
			return
		}

		if !CheckPassword(req.Password, user.PasswordHash) {
			writeJSON(w, http.StatusUnauthorized, ErrorResponse{Error: "invalid email or password"})
			return
		}

		token, err := GenerateToken(user.ID, 	JWTSecret)
		if err != nil {
			writeJSON(w, http.StatusInternalServerError, ErrorResponse{Error: "failed to generate token"})
			return
		}

		writeJSON(w, http.StatusOK, AuthResponse{Token: token, User: user})
	}
}

func GetProfileHandler(db *sql.DB) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		userID, ok := UserIDFromContext(r.Context())
		if !ok {
			writeJSON(w, http.StatusUnauthorized, ErrorResponse{Error: "unauthorized"})
			return
		}
		var user User
		err := db.QueryRow("SELECT id, email, name, created_at FROM users WHERE id = ?", userID).
			Scan(&user.ID, &user.Email, &user.Name, &user.CreatedAt)
		if err != nil {
			writeJSON(w, http.StatusNotFound, ErrorResponse{Error: "user not found"})
			return
		}
		writeJSON(w, http.StatusOK, user)
	}
}

func ListLotsHandler(db *sql.DB) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		rows, err := db.Query("SELECT id, name, lat, lng FROM parking_lots")
		if err != nil {
			writeJSON(w, http.StatusInternalServerError, ErrorResponse{Error: "failed to fetch lots"})
			return
		}

		var lots []ParkingLot
		for rows.Next() {
			var lot ParkingLot
			if err := rows.Scan(&lot.ID, &lot.Name, &lot.Lat, &lot.Lng); err != nil {
				continue
			}
			lots = append(lots, lot)
		}
		rows.Close()

		results := make([]LotWithOccupancy, 0, len(lots))
		for _, lot := range lots {
			var total, occupied int
			db.QueryRow("SELECT COUNT(*) FROM parking_spots WHERE lot_id = ? AND state != 'closed'", lot.ID).Scan(&total)
			db.QueryRow("SELECT COUNT(*) FROM parking_spots WHERE lot_id = ? AND state IN ('parked','reserved')", lot.ID).Scan(&occupied)
			avail := total - occupied
			pct := 0.0
			if total > 0 {
				pct = float64(occupied) / float64(total) * 100
			}
			results = append(results, LotWithOccupancy{
				ParkingLot:  lot,
				Total:       total,
				Occupied:    occupied,
				Available:   avail,
				OccupiedPct: pct,
			})
		}
		writeJSON(w, http.StatusOK, results)
	}
}

func ListSpotsHandler(db *sql.DB) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		lotIDStr := chi.URLParam(r, "lotID")
		lotID, err := strconv.ParseInt(lotIDStr, 10, 64)
		if err != nil {
			writeJSON(w, http.StatusBadRequest, ErrorResponse{Error: "invalid lot ID"})
			return
		}

		rows, err := db.Query(`
			SELECT ps.id, ps.lot_id, ps.label, ps.state,
				se.light_value, se.created_at
			FROM parking_spots ps
			LEFT JOIN (
				SELECT spot_id, light_value, created_at
				FROM sensor_events
				WHERE id IN (SELECT MAX(id) FROM sensor_events GROUP BY spot_id)
			) se ON se.spot_id = ps.id
			WHERE ps.lot_id = ?
			ORDER BY ps.label`, lotID)
		if err != nil {
			writeJSON(w, http.StatusInternalServerError, ErrorResponse{Error: "failed to fetch spots"})
			return
		}
		defer rows.Close()

		spots := []SpotWithSensor{}
		for rows.Next() {
			var s SpotWithSensor
			if err := rows.Scan(&s.ID, &s.LotID, &s.Label, &s.State, &s.LastLightValue, &s.LastEventTime); err != nil {
				continue
			}
			spots = append(spots, s)
		}
		writeJSON(w, http.StatusOK, spots)
	}
}

func ReserveSpotHandler(db *sql.DB) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		userID, ok := UserIDFromContext(r.Context())
		if !ok {
			writeJSON(w, http.StatusUnauthorized, ErrorResponse{Error: "unauthorized"})
			return
		}

		var req ReserveRequest
		if err := json.NewDecoder(r.Body).Decode(&req); err != nil {
			writeJSON(w, http.StatusBadRequest, ErrorResponse{Error: "invalid request body"})
			return
		}

		res, err := ReserveSpot(db, req.SpotID, userID)
		if err != nil {
			writeJSON(w, http.StatusBadRequest, ErrorResponse{Error: err.Error()})
			return
		}

		var lotID int64
		var label string
		db.QueryRow("SELECT lot_id, label FROM parking_spots WHERE id = ?", req.SpotID).Scan(&lotID, &label)
		BroadcastSpotUpdate(req.SpotID, lotID, "reserved", label)

		writeJSON(w, http.StatusCreated, res)
	}
}

func CancelReservationHandler(db *sql.DB) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		userID, ok := UserIDFromContext(r.Context())
		if !ok {
			writeJSON(w, http.StatusUnauthorized, ErrorResponse{Error: "unauthorized"})
			return
		}

		resIDStr := chi.URLParam(r, "reservationID")
		resID, err := strconv.ParseInt(resIDStr, 10, 64)
		if err != nil {
			writeJSON(w, http.StatusBadRequest, ErrorResponse{Error: "invalid reservation ID"})
			return
		}

		var spotID int64
		var label string
		db.QueryRow("SELECT spot_id FROM reservations WHERE id = ?", resID).Scan(&spotID)

		if err := CancelReservation(db, resID, userID); err != nil {
			writeJSON(w, http.StatusBadRequest, ErrorResponse{Error: err.Error()})
			return
		}

		var lotID int64
		db.QueryRow("SELECT lot_id, label FROM parking_spots WHERE id = ?", spotID).Scan(&lotID, &label)
		BroadcastSpotUpdate(spotID, lotID, "available", label)

		writeJSON(w, http.StatusOK, map[string]string{"status": "cancelled"})
	}
}

func SensorReportHandler(db *sql.DB) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		spotIDStr := chi.URLParam(r, "spotID")
		spotID, err := strconv.ParseInt(spotIDStr, 10, 64)
		if err != nil {
			writeJSON(w, http.StatusBadRequest, ErrorResponse{Error: "invalid spot ID"})
			return
		}

		var report SensorReport
		if err := json.NewDecoder(r.Body).Decode(&report); err != nil {
			writeJSON(w, http.StatusBadRequest, ErrorResponse{Error: "invalid request body"})
			return
		}

		spot, err := ProcessSensorReading(db, spotID, report.LightValue)
		if err != nil {
			writeJSON(w, http.StatusBadRequest, ErrorResponse{Error: err.Error()})
			return
		}

		writeJSON(w, http.StatusOK, spot)
	}
}

func ListMyReservationsHandler(db *sql.DB) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		userID, ok := UserIDFromContext(r.Context())
		if !ok {
			writeJSON(w, http.StatusUnauthorized, ErrorResponse{Error: "unauthorized"})
			return
		}

		AutoCancelExpired(db)

		rows, err := db.Query(`
			SELECT r.id, r.spot_id, r.user_id, r.start_time, r.end_time, r.status, ps.label, pl.name
			FROM reservations r
			JOIN parking_spots ps ON ps.id = r.spot_id
			JOIN parking_lots pl ON pl.id = ps.lot_id
			WHERE r.user_id = ?
			ORDER BY r.start_time DESC`, userID)
		if err != nil {
			writeJSON(w, http.StatusInternalServerError, ErrorResponse{Error: "failed to fetch reservations"})
			return
		}
		defer rows.Close()

		reservations := []Reservation{}
		for rows.Next() {
			var res Reservation
			if err := rows.Scan(&res.ID, &res.SpotID, &res.UserID, &res.StartTime, &res.EndTime, &res.Status, &res.SpotLabel, &res.LotName); err != nil {
				continue
			}
			reservations = append(reservations, res)
		}
		writeJSON(w, http.StatusOK, reservations)
	}
}

func GetStatsHandler(db *sql.DB) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		userID, ok := UserIDFromContext(r.Context())
		if !ok {
			writeJSON(w, http.StatusUnauthorized, ErrorResponse{Error: "unauthorized"})
			return
		}

		AutoCancelExpired(db)

		var stats StatsResponse

		db.QueryRow("SELECT COUNT(*) FROM reservations WHERE user_id = ?", userID).Scan(&stats.TotalReservations)
		db.QueryRow("SELECT COUNT(*) FROM reservations WHERE user_id = ? AND status = 'active'", userID).Scan(&stats.ActiveReservations)
		db.QueryRow("SELECT COUNT(*) FROM reservations WHERE user_id = ? AND status = 'completed'", userID).Scan(&stats.CompletedReservations)
		db.QueryRow("SELECT COUNT(*) FROM reservations WHERE user_id = ? AND status = 'cancelled'", userID).Scan(&stats.CancelledReservations)
		db.QueryRow(`
			SELECT COALESCE(SUM(
				CAST(strftime('%s', end_time) AS INTEGER) -
				CAST(strftime('%s', start_time) AS INTEGER)
			) / 60, 0)
			FROM reservations WHERE user_id = ? AND status = 'completed'`,
			userID,
		).Scan(&stats.TotalMinutesParked)

		writeJSON(w, http.StatusOK, stats)
	}
}
