import type { ServerWebSocket, WebSocketHandler } from "bun";
import { db } from "./db";
import { PERM, channelViewerIds, effectivePermissions } from "./permissions";

export type WsData = { userId: string };
type Socket = ServerWebSocket<WsData>;
type Event = { type: string; data: unknown };

const sockets = new Map<string, Set<Socket>>();

export const hub = {
  add(userId: string, ws: Socket) {
    let set = sockets.get(userId);
    if (!set) {
      set = new Set();
      sockets.set(userId, set);
    }
    set.add(ws);
  },

  remove(userId: string, ws: Socket) {
    const set = sockets.get(userId);
    if (!set) return;
    set.delete(ws);
    if (set.size === 0) sockets.delete(userId);
  },

  sendToUser(userId: string, event: Event) {
    const set = sockets.get(userId);
    if (!set) return;
    const payload = JSON.stringify(event);
    for (const ws of set) ws.send(payload);
  },

  sendToUsers(userIds: Iterable<string>, event: Event, exceptUserId?: string) {
    const payload = JSON.stringify(event);
    for (const id of userIds) {
      if (id === exceptUserId) continue;
      const set = sockets.get(id);
      if (!set) continue;
      for (const ws of set) ws.send(payload);
    }
  },

  guildMemberIds(guildId: string): string[] {
    return db
      .query<{ user_id: string }, [string]>("SELECT user_id FROM members WHERE guild_id = ?")
      .all(guildId)
      .map((r) => r.user_id);
  },

  broadcastGuild(guildId: string, event: Event, exceptUserId?: string) {
    this.sendToUsers(this.guildMemberIds(guildId), event, exceptUserId);
  },

  onlineUserIds(): string[] {
    return [...sockets.keys()];
  },
};

export function websocketHandlers(): WebSocketHandler<WsData> {
  return {
    open(ws) {
      hub.add(ws.data.userId, ws);
      ws.send(JSON.stringify({ type: "ready", data: { userId: ws.data.userId } }));
    },

    message(ws, raw) {
      let msg: any;
      try {
        msg = JSON.parse(typeof raw === "string" ? raw : raw.toString());
      } catch {
        return;
      }

      if (msg?.op === "ping") {
        ws.send(JSON.stringify({ type: "pong", data: { t: Date.now() } }));
        return;
      }

      if (msg?.op === "dm.typing" && typeof msg.dmId === "string") {
        const dm = db
          .query<{ user_a: string; user_b: string }, [string]>(
            "SELECT user_a, user_b FROM dm_channels WHERE id = ?",
          )
          .get(msg.dmId);
        if (!dm) return;
        const me = ws.data.userId;
        if (dm.user_a !== me && dm.user_b !== me) return;
        const other = dm.user_a === me ? dm.user_b : dm.user_a;
        hub.sendToUser(other, {
          type: "dm.typing",
          data: { dmId: msg.dmId, userId: me },
        });
        return;
      }

      if (msg?.op === "typing" && typeof msg.channelId === "string") {
        const row = db
          .query<{ guild_id: string }, [string]>("SELECT guild_id FROM channels WHERE id = ?")
          .get(msg.channelId);
        if (!row) return;
        const perms = effectivePermissions(row.guild_id, msg.channelId, ws.data.userId);
        if ((perms & (PERM.VIEW | PERM.SEND)) !== (PERM.VIEW | PERM.SEND)) return;
        hub.sendToUsers(
          channelViewerIds(row.guild_id, msg.channelId),
          { type: "typing.start", data: { channelId: msg.channelId, userId: ws.data.userId } },
          ws.data.userId,
        );
      }
    },

    close(ws) {
      hub.remove(ws.data.userId, ws);
    },
  };
}
