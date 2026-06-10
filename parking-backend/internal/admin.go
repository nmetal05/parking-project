package internal

import (
	"database/sql"
	_ "embed"
	"fmt"
	"html/template"
	"net/http"
	"strconv"

	"github.com/go-chi/chi/v5"
)

//go:embed templates/admin.html
var adminHTML string

//go:embed templates/lots.html
var lotsHTML string

//go:embed templates/spots.html
var spotsHTML string

//go:embed templates/events.html
var eventsHTML string

type adminLot struct {
	ID   int64
	Name string
	Lat  float64
	Lng  float64
}

type adminSpot struct {
	ID    int64
	Label string
	State string
}

type adminEvent struct {
	Label      string
	State      string
	LightValue int
	CreatedAt  string
}

type adminLotsData struct {
	Lots []adminLot
}

type adminSpotsData struct {
	LotID   int64
	LotName string
	Spots   []adminSpot
}

type adminEventData struct {
	Events []adminEvent
}

func renderLots(w http.ResponseWriter, db *sql.DB) {
	rows, err := db.Query("SELECT id, name, lat, lng FROM parking_lots ORDER BY name")
	if err != nil {
		http.Error(w, err.Error(), 500)
		return
	}
	defer rows.Close()

	var lots []adminLot
	for rows.Next() {
		var l adminLot
		rows.Scan(&l.ID, &l.Name, &l.Lat, &l.Lng)
		lots = append(lots, l)
	}

	tmpl, _ := template.New("lots").Parse(lotsHTML)
	w.Header().Set("Content-Type", "text/html; charset=utf-8")
	tmpl.Execute(w, adminLotsData{Lots: lots})
}

func renderSpotsByLot(w http.ResponseWriter, db *sql.DB, lotID int64) {
	var lotName string
	db.QueryRow("SELECT name FROM parking_lots WHERE id = ?", lotID).Scan(&lotName)

	rows, err := db.Query("SELECT id, label, state FROM parking_spots WHERE lot_id = ? ORDER BY label", lotID)
	if err != nil {
		http.Error(w, err.Error(), 500)
		return
	}
	defer rows.Close()

	var spots []adminSpot
	for rows.Next() {
		var s adminSpot
		rows.Scan(&s.ID, &s.Label, &s.State)
		spots = append(spots, s)
	}

	tmpl, _ := template.New("spots").Parse(spotsHTML)
	w.Header().Set("Content-Type", "text/html; charset=utf-8")
	tmpl.Execute(w, adminSpotsData{LotID: lotID, LotName: lotName, Spots: spots})
}

func AdminPageHandler(db *sql.DB) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		tmpl, err := template.New("admin").Parse(adminHTML)
		if err != nil {
			http.Error(w, err.Error(), 500)
			return
		}
		w.Header().Set("Content-Type", "text/html; charset=utf-8")
		tmpl.Execute(w, nil)
	}
}

func AdminLotsHandler(db *sql.DB) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		renderLots(w, db)
	}
}

func AdminAddLotHandler(db *sql.DB) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		r.ParseForm()
		name := r.FormValue("name")
		latStr := r.FormValue("lat")
		lngStr := r.FormValue("lng")

		lat, err1 := strconv.ParseFloat(latStr, 64)
		lng, err2 := strconv.ParseFloat(lngStr, 64)
		if name == "" || err1 != nil || err2 != nil {
			http.Error(w, "name, lat, and lng are required", 400)
			return
		}

		db.Exec("INSERT INTO parking_lots (name, lat, lng) VALUES (?, ?, ?)", name, lat, lng)

		var lotID int64
		db.QueryRow("SELECT id FROM parking_lots WHERE name = ? AND lat = ? AND lng = ?", name, lat, lng).Scan(&lotID)

		for i := 1; i <= 5; i++ {
			db.Exec("INSERT INTO parking_spots (lot_id, label, state) VALUES (?, ?, 'available')",
				lotID, fmt.Sprintf("P%d", i))
		}

		renderLots(w, db)
	}
}

func AdminDeleteLotHandler(db *sql.DB) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		lotIDStr := chi.URLParam(r, "lotID")
		lotID, err := strconv.ParseInt(lotIDStr, 10, 64)
		if err != nil {
			http.Error(w, "invalid lot ID", 400)
			return
		}

		db.Exec("DELETE FROM sensor_events WHERE spot_id IN (SELECT id FROM parking_spots WHERE lot_id = ?)", lotID)
		db.Exec("DELETE FROM reservations WHERE spot_id IN (SELECT id FROM parking_spots WHERE lot_id = ?)", lotID)
		db.Exec("DELETE FROM parking_spots WHERE lot_id = ?", lotID)
		db.Exec("DELETE FROM parking_lots WHERE id = ?", lotID)

		renderLots(w, db)
	}
}

func AdminLotSpotsHandler(db *sql.DB) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		lotIDStr := chi.URLParam(r, "lotID")
		lotID, err := strconv.ParseInt(lotIDStr, 10, 64)
		if err != nil {
			http.Error(w, "invalid lot ID", 400)
			return
		}
		renderSpotsByLot(w, db, lotID)
	}
}

func AdminSimulateHandler(db *sql.DB) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		spotIDStr := chi.URLParam(r, "spotID")
		spotID, err := strconv.ParseInt(spotIDStr, 10, 64)
		if err != nil {
			http.Error(w, "invalid spot ID", 400)
			return
		}

		dark := r.URL.Query().Get("dark") == "true"
		lightValue := 1000
		if dark {
			lightValue = 100
		}

		ProcessSensorReading(db, spotID, lightValue)

		var lotID int64
		db.QueryRow("SELECT lot_id FROM parking_spots WHERE id = ?", spotID).Scan(&lotID)
		renderSpotsByLot(w, db, lotID)
	}
}

func AdminAddSpotHandler(db *sql.DB) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		r.ParseForm()
		lotIDStr := r.FormValue("lot_id")
		label := r.FormValue("label")

		lotID, err := strconv.ParseInt(lotIDStr, 10, 64)
		if err != nil || label == "" {
			http.Error(w, "invalid lot_id or label", 400)
			return
		}

		db.Exec("INSERT INTO parking_spots (lot_id, label, state) VALUES (?, ?, 'available')", lotID, label)
		renderSpotsByLot(w, db, lotID)
	}
}

func AdminCloseSpotHandler(db *sql.DB) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		spotIDStr := chi.URLParam(r, "spotID")
		spotID, err := strconv.ParseInt(spotIDStr, 10, 64)
		if err != nil {
			http.Error(w, "invalid spot ID", 400)
			return
		}

		db.Exec("UPDATE parking_spots SET state = 'closed' WHERE id = ?", spotID)
		db.Exec("UPDATE reservations SET status = 'cancelled', end_time = datetime('now') WHERE spot_id = ? AND status = 'active'", spotID)

		var lotID int64
		var label string
		db.QueryRow("SELECT lot_id, label FROM parking_spots WHERE id = ?", spotID).Scan(&lotID, &label)
		BroadcastSpotUpdate(spotID, lotID, "closed", label)
		renderSpotsByLot(w, db, lotID)
	}
}

func AdminOpenSpotHandler(db *sql.DB) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		spotIDStr := chi.URLParam(r, "spotID")
		spotID, err := strconv.ParseInt(spotIDStr, 10, 64)
		if err != nil {
			http.Error(w, "invalid spot ID", 400)
			return
		}

		db.Exec("UPDATE parking_spots SET state = 'available' WHERE id = ?", spotID)

		var lotID int64
		var label string
		db.QueryRow("SELECT lot_id, label FROM parking_spots WHERE id = ?", spotID).Scan(&lotID, &label)
		BroadcastSpotUpdate(spotID, lotID, "available", label)

		renderSpotsByLot(w, db, lotID)
	}
}

func AdminDeleteSpotHandler(db *sql.DB) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		spotIDStr := chi.URLParam(r, "spotID")
		spotID, err := strconv.ParseInt(spotIDStr, 10, 64)
		if err != nil {
			http.Error(w, "invalid spot ID", 400)
			return
		}

		var lotID int64
		var label string
		db.QueryRow("SELECT lot_id, label FROM parking_spots WHERE id = ?", spotID).Scan(&lotID, &label)

		db.Exec("DELETE FROM sensor_events WHERE spot_id = ?", spotID)
		db.Exec("DELETE FROM reservations WHERE spot_id = ?", spotID)
		db.Exec("DELETE FROM parking_spots WHERE id = ?", spotID)

		BroadcastSpotUpdate(spotID, lotID, "deleted", label)

		renderSpotsByLot(w, db, lotID)
	}
}

func AdminCloseLotHandler(db *sql.DB) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		lotIDStr := chi.URLParam(r, "lotID")
		lotID, err := strconv.ParseInt(lotIDStr, 10, 64)
		if err != nil {
			http.Error(w, "invalid lot ID", 400)
			return
		}

		db.Exec("UPDATE parking_spots SET state = 'closed' WHERE lot_id = ?", lotID)
		db.Exec(`UPDATE reservations SET status = 'cancelled', end_time = datetime('now')
			WHERE spot_id IN (SELECT id FROM parking_spots WHERE lot_id = ?) AND status = 'active'`, lotID)

		rows, _ := db.Query("SELECT id, label FROM parking_spots WHERE lot_id = ?", lotID)
		if rows != nil {
			for rows.Next() {
				var sid int64
				var lbl string
				rows.Scan(&sid, &lbl)
				BroadcastSpotUpdate(sid, lotID, "closed", lbl)
			}
			rows.Close()
		}

		renderLots(w, db)
	}
}

func AdminOpenLotHandler(db *sql.DB) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		lotIDStr := chi.URLParam(r, "lotID")
		lotID, err := strconv.ParseInt(lotIDStr, 10, 64)
		if err != nil {
			http.Error(w, "invalid lot ID", 400)
			return
		}

		db.Exec("UPDATE parking_spots SET state = 'available' WHERE lot_id = ? AND state = 'closed'", lotID)

		rows, _ := db.Query("SELECT id, label FROM parking_spots WHERE lot_id = ?", lotID)
		if rows != nil {
			for rows.Next() {
				var sid int64
				var lbl string
				rows.Scan(&sid, &lbl)
				BroadcastSpotUpdate(sid, lotID, "available", lbl)
			}
			rows.Close()
		}

		renderLots(w, db)
	}
}

func AdminEventsHandler(db *sql.DB) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		rows, err := db.Query(`
			SELECT se.light_value, se.state, se.created_at, ps.label
			FROM sensor_events se
			JOIN parking_spots ps ON ps.id = se.spot_id
			ORDER BY se.id DESC LIMIT 20`)
		if err != nil {
			http.Error(w, err.Error(), 500)
			return
		}
		defer rows.Close()

		var events []adminEvent
		for rows.Next() {
			var e adminEvent
			rows.Scan(&e.LightValue, &e.State, &e.CreatedAt, &e.Label)
			if len(e.CreatedAt) >= 8 {
				e.CreatedAt = e.CreatedAt[len(e.CreatedAt)-8:]
			}
			events = append(events, e)
		}

		tmpl, _ := template.New("events").Parse(eventsHTML)
		w.Header().Set("Content-Type", "text/html; charset=utf-8")
		tmpl.Execute(w, adminEventData{Events: events})
	}
}
