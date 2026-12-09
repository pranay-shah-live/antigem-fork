# Marvis (follow-up)

Marvis is the planned replacement for Jarvis and Teams: one assistant that keeps
Jarvis's voice and hands-free control and Teams' members, chats and shared work,
without the seam between them.

This branch keeps the Jarvis and Teams code so Marvis can be built from them.
Nothing here is removed until Marvis replaces it:

- `app/src/main/java/ai/antigem/data/jarvis/` and `ui/jarvis/` - voice, wake,
  overlay, MCP and the settings pages.
- `app/src/main/java/ai/antigem/data/teams/` and `ui/teams/` - members, teams,
  chats, tasks, routines, the engine and the safety layer.

When Marvis lands, remove the old Jarvis/Teams entry points (tiles, overlays,
settings sections, MCP servers, home-screen shortcuts) together, not one at a
time, so the user never sees two assistants at once. Keep the storage format for
members and chats until a migration moves them to Marvis's own format.
