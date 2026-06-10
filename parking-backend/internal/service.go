package internal

import (
	"database/sql"
	"fmt"
)

func ProcessSensorReading(db *sql.DB, spotID int64, lightValue int) (*ParkingSpot, error) {
	var spot ParkingSpot
	err := db.QueryRow("SELECT id, lot_id, label, state FROM parking_spots WHERE id = ?", spotID).
		Scan(&spot.ID, &spot.LotID, &spot.Label, &spot.State)
	if err != nil {
		return nil, fmt.Errorf("spot not found: %w", err)
	}

	if spot.State == "closed" {
		return &spot, nil
	}

	lightThreshold := 500
	var newState string
	if lightValue < lightThreshold {
		newState = "parked"
	} else {
		var activeCount int
		db.QueryRow(
			"SELECT COUNT(*) FROM reservations WHERE spot_id = ? AND status = 'active'",
			spotID,
		).Scan(&activeCount)
		if activeCount > 0 {
			newState = "reserved"
		} else {
			newState = "available"
		}
	}

	_, err = db.Exec("UPDATE parking_spots SET state = ? WHERE id = ?", newState, spotID)
	if err != nil {
		return nil, fmt.Errorf("update spot state: %w", err)
	}

	spot.State = newState

	if newState == "parked" {
		db.Exec(
			"UPDATE reservations SET status = 'completed', end_time = datetime('now') WHERE spot_id = ? AND status = 'active'",
			spotID,
		)
	}

	_, err = db.Exec(
		"INSERT INTO sensor_events (spot_id, light_value, state) VALUES (?, ?, ?)",
		spotID, lightValue, newState,
	)
	if err != nil {
		return nil, fmt.Errorf("log sensor event: %w", err)
	}

	BroadcastSpotUpdate(spot.ID, spot.LotID, newState, spot.Label)

	return &spot, nil
}

func ReserveSpot(db *sql.DB, spotID, userID int64) (*Reservation, error) {
	var spotState string
	err := db.QueryRow("SELECT state FROM parking_spots WHERE id = ?", spotID).Scan(&spotState)
	if err != nil {
		return nil, fmt.Errorf("spot not found: %w", err)
	}
	if spotState != "available" {
		return nil, fmt.Errorf("spot is not available (current state: %s)", spotState)
	}

	_, err = db.Exec("UPDATE parking_spots SET state = 'reserved' WHERE id = ?", spotID)
	if err != nil {
		return nil, fmt.Errorf("update spot: %w", err)
	}

	res := &Reservation{}
	err = db.QueryRow(
		`INSERT INTO reservations (spot_id, user_id, start_time, end_time, status)
		 VALUES (?, ?, datetime('now'), datetime('now', '+15 minutes'), 'active')
		 RETURNING id, spot_id, user_id, start_time, end_time, status`,
		spotID, userID,
	).Scan(&res.ID, &res.SpotID, &res.UserID, &res.StartTime, &res.EndTime, &res.Status)
	if err != nil {
		return nil, fmt.Errorf("create reservation: %w", err)
	}

	return res, nil
}

func AutoCancelExpired(db *sql.DB) {
	rows, err := db.Query(
		`SELECT id, spot_id FROM reservations
		 WHERE status = 'active' AND datetime(end_time) < datetime('now')`,
	)
	if err != nil {
		return
	}
	defer rows.Close()

	type expired struct{ id, spotID int64 }
	var expiredList []expired
	for rows.Next() {
		var e expired
		rows.Scan(&e.id, &e.spotID)
		expiredList = append(expiredList, e)
	}

	for _, e := range expiredList {
		db.Exec("UPDATE reservations SET status = 'cancelled' WHERE id = ?", e.id)
		db.Exec("UPDATE parking_spots SET state = 'available' WHERE id = ?", e.spotID)
	}
}

func CancelReservation(db *sql.DB, reservationID, userID int64) error {
	res, err := db.Exec(
		"UPDATE reservations SET status = 'cancelled' WHERE id = ? AND user_id = ? AND status = 'active'",
		reservationID, userID,
	)
	if err != nil {
		return err
	}
	n, _ := res.RowsAffected()
	if n == 0 {
		return fmt.Errorf("reservation not found or already cancelled")
	}

	var spotID int64
	db.QueryRow("SELECT spot_id FROM reservations WHERE id = ?", reservationID).Scan(&spotID)
	db.Exec("UPDATE parking_spots SET state = 'available' WHERE id = ?", spotID)

	return nil
}
