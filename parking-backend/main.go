package main

import (
	"log"
	"net/http"
	"os"

	"parking-backend/internal"

	"github.com/go-chi/chi/v5"
	chimw "github.com/go-chi/chi/v5/middleware"
	"github.com/joho/godotenv"
)

func corsMiddleware(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Access-Control-Allow-Origin", "*")
		w.Header().Set("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, OPTIONS")
		w.Header().Set("Access-Control-Allow-Headers", "Content-Type, Authorization")
		if r.Method == "OPTIONS" {
			w.WriteHeader(http.StatusNoContent)
			return
		}
		next.ServeHTTP(w, r)
	})
}

func main() {
	godotenv.Load()

	port := os.Getenv("PORT")
	if port == "" {
		port = "8080"
	}

	dbPath := os.Getenv("DB_PATH")
	if dbPath == "" {
		dbPath = "parking.db"
	}

	secret := os.Getenv("JWT_SECRET")
	if secret == "" {
		var err error
		secret, err = internal.GenerateSecret()
		if err != nil {
			log.Fatalf("failed to generate JWT secret: %v", err)
		}
		log.Println("Generated random JWT_SECRET (set JWT_SECRET env var for consistency)")
	}
	internal.JWTSecret = secret

	db, err := internal.InitDB(dbPath)
	if err != nil {
		log.Fatalf("database init: %v", err)
	}
	defer db.Close()

	if err := internal.SeedData(db); err != nil {
		log.Printf("seed data: %v", err)
	}

	r := chi.NewRouter()
	r.Use(chimw.Logger)
	r.Use(chimw.Recoverer)
	r.Use(corsMiddleware)

	r.Route("/api", func(r chi.Router) {
		r.Post("/auth/register", internal.RegisterHandler(db))
		r.Post("/auth/login", internal.LoginHandler(db))

		r.Get("/lots", internal.ListLotsHandler(db))
		r.Get("/lots/{lotID}/spots", internal.ListSpotsHandler(db))

		r.Post("/sensors/{spotID}/state", internal.SensorReportHandler(db))

		r.Group(func(r chi.Router) {
			r.Use(internal.AuthMiddleware(secret))
			r.Get("/auth/me", internal.GetProfileHandler(db))
			r.Post("/spots/reserve", internal.ReserveSpotHandler(db))
			r.Put("/reservations/{reservationID}/cancel", internal.CancelReservationHandler(db))
			r.Get("/reservations", internal.ListMyReservationsHandler(db))
			r.Get("/reservations/stats", internal.GetStatsHandler(db))
		})
	})

	r.Get("/admin", internal.AdminPageHandler(db))
	r.Get("/admin/lots", internal.AdminLotsHandler(db))
	r.Post("/admin/lots/add", internal.AdminAddLotHandler(db))
	r.Post("/admin/lots/{lotID}/close", internal.AdminCloseLotHandler(db))
	r.Post("/admin/lots/{lotID}/open", internal.AdminOpenLotHandler(db))
	r.Post("/admin/lots/{lotID}/delete", internal.AdminDeleteLotHandler(db))
	r.Get("/admin/lots/{lotID}/spots", internal.AdminLotSpotsHandler(db))
	r.Post("/admin/simulate/{spotID}", internal.AdminSimulateHandler(db))
	r.Post("/admin/spots/add", internal.AdminAddSpotHandler(db))
	r.Post("/admin/spots/{spotID}/close", internal.AdminCloseSpotHandler(db))
	r.Post("/admin/spots/{spotID}/open", internal.AdminOpenSpotHandler(db))
	r.Post("/admin/spots/{spotID}/delete", internal.AdminDeleteSpotHandler(db))
	r.Get("/admin/events", internal.AdminEventsHandler(db))

	r.Get("/ws", internal.HandleWS)

	log.Printf("Server starting on :%s", port)
	log.Fatal(http.ListenAndServe(":"+port, r))
}
