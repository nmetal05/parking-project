package internal

import (
	"encoding/json"
	"log"
	"net/http"
	"sync"

	"github.com/gorilla/websocket"
)

var upgrader = websocket.Upgrader{
	CheckOrigin: func(r *http.Request) bool { return true },
}

type WSMessage struct {
	Type   string `json:"type"`
	LotID  int64  `json:"lot_id,omitempty"`
	SpotID int64  `json:"spot_id,omitempty"`
	State  string `json:"state,omitempty"`
	Label  string `json:"label,omitempty"`
}

type WSHub struct {
	mu      sync.RWMutex
	clients map[*websocket.Conn]bool
}

var Hub = &WSHub{clients: make(map[*websocket.Conn]bool)}

func (h *WSHub) Add(c *websocket.Conn) {
	h.mu.Lock()
	h.clients[c] = true
	h.mu.Unlock()
}

func (h *WSHub) Remove(c *websocket.Conn) {
	h.mu.Lock()
	delete(h.clients, c)
	h.mu.Unlock()
}

func (h *WSHub) Broadcast(msg WSMessage) {
	data, err := json.Marshal(msg)
	if err != nil {
		return
	}
	h.mu.RLock()
	defer h.mu.RUnlock()
	for c := range h.clients {
		if err := c.WriteMessage(websocket.TextMessage, data); err != nil {
			log.Printf("ws write error: %v", err)
			c.Close()
			go h.Remove(c)
		}
	}
}

func HandleWS(w http.ResponseWriter, r *http.Request) {
	c, err := upgrader.Upgrade(w, r, nil)
	if err != nil {
		log.Printf("ws upgrade: %v", err)
		return
	}
	Hub.Add(c)
	defer func() { Hub.Remove(c); c.Close() }()

	for {
		_, _, err := c.ReadMessage()
		if err != nil {
			break
		}
	}
}

func BroadcastSpotUpdate(spotID, lotID int64, state, label string) {
	Hub.Broadcast(WSMessage{
		Type:   "spot_update",
		LotID:  lotID,
		SpotID: spotID,
		State:  state,
		Label:  label,
	})
}
