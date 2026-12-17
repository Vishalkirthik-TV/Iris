# DEC-016: Decoupled Place Search and Low-Obstacle Route Planner
- **Status:** Accepted (2026-12-17)
- **Decision:** Add a user-initiated `Routes` tab that searches destinations via OpenStreetMap Nominatim and scores pedestrian alternatives from OSRM by O&M obstacle risk (road class, crossings, turn count), with offline fallback, completely decoupled from Brain 1's offline reflex loop.
- **Why:** Blind users need help choosing calmer, sidewalk-rich paths with fewer high-risk crossings before walking, while Brain 1 must stay 100% offline and `<60 ms` for real-time obstacle avoidance.
- **Rejected:** Putting network calls inside `ReflexCoordinator` (violates Brain 1 offline safety boundary); requiring paid proprietary map SDK keys for alpha testing (adds setup friction); claiming routes are guaranteed obstacle-free (maps cannot see temporary sidewalk obstacles).
- **Trade-off:** Public OSM/OSRM endpoints require internet for live geocoding/routing and have rate limits; offline fallback provides heuristic guidance only until local map packs or Google Maps/Valhalla integration is added.
- **Revisit When:** Dedicated pedestrian accessibility routing (Valhalla/OpenRouteService with tactile-paving and curb-cut tags) or offline map tiles are prioritized.
