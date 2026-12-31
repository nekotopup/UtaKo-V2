#!/usr/bin/env node
"use strict";

/*
 * WebSocket "Dengar Bersama" (/v1/live).
 * Menerima protokol Protobuf klien Utako (Android/desktop) dan protokol JSON Auvalys;
 * state ruang tetap di memori.
 * Jalankan: node server/live.js
 *   PORT=8787 SUPABASE_URL=... SUPABASE_ANON_KEY=... ALLOW_ANON=false node server/live.js
 */

const http = require("http");
const crypto = require("crypto");
const fs = require("fs");
const os = require("os");

const PORT = Number(process.env.PORT || 8787);
const SUPABASE_URL = process.env.SUPABASE_URL;
const SUPABASE_ANON_KEY = process.env.SUPABASE_ANON_KEY;
// Klien Utako memakai nama tampilan di pesan create/join, jadi anonim diizinkan secara default.
const ALLOW_ANON = process.env.ALLOW_ANON !== "false";
const MAX_FRAME = 1 << 20; // 1 MiB
const MAX_QUEUE = 100;
const DAY_MS = 86_400_000;
const CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
const CHAT_MAX = 100;
const CHAT_MAX_LEN = 300;
const CHAT_ROOM_GAP_MS = 1000;
const CHAT_GLOBAL_GAP_MS = 4000;

const VIDEO_ID = /^[A-Za-z0-9_-]{11}$/;

function id() { return crypto.randomUUID(); }
function code() {
    const bytes = crypto.getRandomValues(new Uint8Array(8));
    let c = "";
    for (const b of bytes) c += CODE_ALPHABET[b % CODE_ALPHABET.length];
    return c;
}
function sha(s) { return crypto.createHash("sha256").update(s).digest("hex"); }
function now() { return Date.now(); }

// ---------- Protobuf wire codec (kompatibel dengan Wire.kt klien Utako) ----------
function pbReadVarint(buf, cursor) {
    let result = 0, shift = 0;
    while (cursor.i < buf.length) {
        const b = buf[cursor.i++];
        result += (b & 127) * Math.pow(2, shift);
        if (b < 128) return result;
        shift += 7;
        if (shift > 63) throw new Error("bad varint");
    }
    throw new Error("truncated varint");
}
function pbParse(buf) {
    const out = [];
    const cursor = { i: 0 };
    while (cursor.i < buf.length) {
        const raw = pbReadVarint(buf, cursor);
        const n = Math.floor(raw / 8), w = raw & 7;
        if (n <= 0) throw new Error("bad field");
        if (w === 0) out.push({ n, w, v: pbReadVarint(buf, cursor) });
        else if (w === 2) {
            const len = pbReadVarint(buf, cursor);
            if (len < 0 || cursor.i + len > buf.length) throw new Error("bad length");
            out.push({ n, w, v: buf.subarray(cursor.i, cursor.i + len) });
            cursor.i += len;
        } else if (w === 5) {
            if (cursor.i + 4 > buf.length) throw new Error("truncated fixed32");
            out.push({ n, w, v: buf.readUInt32LE(cursor.i) }); cursor.i += 4;
        } else if (w === 1) {
            if (cursor.i + 8 > buf.length) throw new Error("truncated fixed64");
            cursor.i += 8;
        } else throw new Error("unsupported wire type");
    }
    return out;
}
function pbField(fs, n) { return fs.find((f) => f.n === n); }
function pbStr(fs, n, fallback = "") { const f = pbField(fs, n); return f && f.w === 2 ? f.v.toString("utf8") : fallback; }
function pbNum(fs, n, fallback = 0) { const f = pbField(fs, n); return f && f.w === 0 ? f.v : fallback; }
function pbBool(fs, n) { return pbNum(fs, n) !== 0; }
function pbBytes(fs, n) { const f = pbField(fs, n); return f && f.w === 2 ? f.v : null; }
function pbFloat(fs, n, fallback = 0) {
    const f = pbField(fs, n);
    if (!f || f.w !== 5) return fallback;
    const b = Buffer.allocUnsafe(4); b.writeUInt32LE(f.v >>> 0); return b.readFloatLE(0);
}
function pbRepeated(fs, n) { return fs.filter((f) => f.n === n && f.w === 2).map((f) => pbParse(f.v)); }
class PbWriter {
    constructor() { this.chunks = []; }
    raw(buf) { this.chunks.push(buf); return this; }
    varintBytes(value) {
        let n = BigInt(Math.trunc(value));
        if (n < 0n) n = BigInt.asUintN(64, n);
        const bytes = [];
        do { let b = Number(n & 127n); n >>= 7n; if (n > 0n) b |= 128; bytes.push(b); } while (n > 0n);
        return Buffer.from(bytes);
    }
    tag(n, w) { return this.varintBytes(n * 8 + w); }
    varintField(n, v) { return this.raw(this.tag(n, 0)).raw(this.varintBytes(v)); }
    bool(n, v) { return v ? this.varintField(n, 1) : this; }
    float(n, v) { const b = Buffer.allocUnsafe(4); b.writeFloatLE(Number(v) || 0, 0); return this.raw(this.tag(n, 5)).raw(b); }
    bytes(n, v) { const b = Buffer.isBuffer(v) ? v : Buffer.from(v || []); return this.raw(this.tag(n, 2)).raw(this.varintBytes(b.length)).raw(b); }
    string(n, v) { return v && String(v).length ? this.bytes(n, Buffer.from(String(v), "utf8")) : this; }
    message(n, fn) { const w = new PbWriter(); fn(w); return this.bytes(n, w.result()); }
    result() { return Buffer.concat(this.chunks); }
}
function pbEnvelope(type, payload = Buffer.alloc(0)) {
    return new PbWriter().string(1, type).bytes(2, payload).result();
}
function pbDecodeEnvelope(buf) {
    const fs = pbParse(buf);
    const type = pbStr(fs, 1);
    if (!/^[a-z][a-z0-9_]{0,63}$/.test(type)) throw new Error("bad message type");
    return { type, payload: pbBytes(fs, 2) || Buffer.alloc(0) };
}
function pbTrack(song) {
    const durationMs = Math.max(0, Math.round((song.durationSec || 0) * 1000));
    return new PbWriter().string(1, song.id).string(2, song.title).string(3, song.artist)
        .varintField(5, durationMs).string(6, `https://i.ytimg.com/vi/${song.id}/mqdefault.jpg`).result();
}
function decodePbTrackFields(fs) {
    return { id: pbStr(fs, 1), title: pbStr(fs, 2).slice(0, 200), artist: pbStr(fs, 3).slice(0, 200), durationSec: Math.floor(pbNum(fs, 5) / 1000) };
}
function decodePbTrack(buf) { return decodePbTrackFields(pbParse(buf)); }

// ---------- Obrolan (chat) helpers: teks bersih, satu baris, 1..300 karakter ----------
function cleanChatText(raw) {
    if (typeof raw !== "string") return "";
    let out = "";
    let lastSpace = false;
    for (const ch of raw) {
        let c = ch;
        if (c === "\n" || c === "\r" || c === "\t") c = " ";
        else if (c < " " || c === "\u007f") continue;
        if (c === " ") {
            if (lastSpace || out.length === 0) continue;
            lastSpace = true;
        } else lastSpace = false;
        out += c;
    }
    out = out.trim();
    if (!out) return "";
    return Array.from(out).length > CHAT_MAX_LEN ? "" : out;
}
function pbChatMsg(m) {
    const w = new PbWriter().string(1, m.id).string(2, m.userId).string(3, m.userName).string(4, m.text).varintField(5, m.ts);
    if (m.reply) w.string(6, m.reply.id || "").string(7, m.reply.userName || "").string(8, m.reply.text || "");
    if (m.edited) w.varintField(9, m.edited);
    return w.result();
}
function pbChatHistory(channel, msgs, selfId) {
    const w = new PbWriter().string(1, channel);
    for (const m of msgs) w.bytes(2, pbChatMsg(m));
    if (selfId) w.string(3, selfId);
    return w.result();
}
function cleanChatQuote(raw) {
    const s = String(raw || "").replace(/\s+/g, " ").trim();
    if (!s) return "";
    return Array.from(s).slice(0, 80).join("");
}

function validSong(s) {
    return s &&
        VIDEO_ID.test(s.id) &&
        typeof s.title === "string" && s.title.length >= 1 && s.title.length <= 200 &&
        typeof s.artist === "string" && s.artist.length <= 200 &&
        Number.isInteger(s.durationSec) && s.durationSec >= 0 && s.durationSec <= DAY_MS;
}

class AuthError extends Error {
    constructor(code, message) {
        super(message);
        this.code = code;
    }
}

async function resolveUser(req) {
    const url = new URL(req.url, `http://${req.headers.host || "localhost"}`);
    const token =
        (req.headers.authorization || "").replace(/^Bearer\s+/i, "") ||
        url.searchParams.get("token") ||
        "";

    if (!token) {
        if (ALLOW_ANON) {
            return { id: `anon:${id()}`, name: "Tamu", avatar: null };
        }
        throw new AuthError("need_username", "Masuk dulu atau berikan token.");
    }

    if (SUPABASE_URL && SUPABASE_ANON_KEY) {
        const res = await fetch(`${SUPABASE_URL}/auth/v1/user`, {
            headers: {
                Authorization: `Bearer ${token}`,
                apikey: SUPABASE_ANON_KEY,
            },
        });
        if (!res.ok) throw new AuthError("invalid_token", "Token Supabase tidak valid.");
        const data = await res.json();
        return {
            id: data.id,
            name:
                data.raw_user_meta_data?.user_name ||
                data.email?.split("@")[0] ||
                "pengguna",
            avatar: data.avatar_url || data.raw_user_meta_data?.avatar_url || null,
        };
    }

    // Mode dev tanpa Supabase: token ditoleransi, identitas diturunkan dari hash token.
    return { id: `dev:${sha(token).slice(0, 16)}`, name: "guest", avatar: null };
}

class Room {
    constructor(host, title, isPublic) {
        this.id = id();
        this.code = code();
        this.host = host.id;
        this.title = title || "";
        this.isPublic = Boolean(isPublic);
        this.createdAt = now();
        this.endedAt = null;
        this.control = "host"; // "host" atau "all"
        this.allowSuggest = false;
        this.members = new Map();
        this.members.set(host.id, {
            id: host.id,
            name: host.name,
            avatar: host.avatar,
            joinedAt: now(),
            muted: false,
        });
        this.queue = [];
        this.track = null;
        this.volume = 1;
        this.revision = 0;
        this.play = { currentId: null, index: 0, pos: 0, updatedAt: now(), playing: false };
        this.suggestions = new Map();
        this.chat = [];
    }

    memberList() {
        return Array.from(this.members.values());
    }

    snapshot() {
        return {
            id: this.id,
            code: this.code,
            host: this.host,
            title: this.title,
            isPublic: this.isPublic,
            endedAt: this.endedAt,
            control: this.control,
            allowSuggest: this.allowSuggest,
            members: this.memberList(),
            queue: this.queue,
            play: this.play,
            suggestions: Array.from(this.suggestions.values()),
            chat: this.chat.slice(-100),
        };
    }
}

class LiveServer {
    constructor() {
        this.rooms = new Map(); // id -> Room
        this.byCode = new Map(); // code -> id
        this.sockets = new Map(); // WebSocket -> { user, roomId, protocol }
        this.pendingJoins = new Map(); // userId -> { ws, code, name }
        this.globalChat = []; // Obrolan umum: maks 100 pesan terakhir
        this.globalSubs = new Set(); // WebSocket yang berlangganan Obrolan umum (proto atau JSON)
    }

    send(ws, event) {
        if (!ws || ws.destroyed) return;
        try { sendFrame(ws, JSON.stringify(event), 1); } catch (_) {}
    }

    sendProto(ws, type, payload = Buffer.alloc(0)) {
        if (!ws || ws.destroyed) return;
        try { sendFrame(ws, pbEnvelope(type, payload), 2); } catch (_) {}
    }

    sendProtoError(ws, code, message) {
        this.sendProto(ws, "error", new PbWriter().string(1, code).string(2, message).result());
    }

    sendError(ws, code, message) {
        const u = this.sockets.get(ws);
        if (u && u.protocol === "proto") { this.sendProtoError(ws, code, message); return; }
        this.send(ws, { t: "error", code, message });
    }

    broadcast(room, event, exceptWs) {
        for (const [ws] of this.sockets) {
            if (ws === exceptWs) continue;
            const u = this.sockets.get(ws);
            // Klien Protobuf tidak pernah menerima frame JSON; pesan JSON hanya untuk klien JSON.
            if (u && u.roomId === room.id && u.protocol !== "proto") this.send(ws, event);
        }
    }

    broadcastProto(room, type, payload, exceptWs) {
        for (const [ws] of this.sockets) {
            if (ws === exceptWs) continue;
            const u = this.sockets.get(ws);
            if (u && u.roomId === room.id && u.protocol === "proto") this.sendProto(ws, type, payload);
        }
    }

    socketOfUser(userId) {
        for (const [ws, u] of this.sockets) if (u.user.id === userId) return ws;
        return null;
    }

    roomOf(ws) {
        const u = this.sockets.get(ws);
        return u && u.roomId ? this.rooms.get(u.roomId) : null;
    }

    async handleConnect(ws, req) {
        let user;
        try {
            user = await resolveUser(req);
        } catch (err) {
            try {
                ws.write(
                    `HTTP/1.1 401 Unauthorized\r\nConnection: close\r\n\r\n${err.message || "unauthorized"}\r\n`,
                );
            } catch (_) {}
            ws.destroy();
            return;
        }

        ws.user = user;
        this.sockets.set(ws, { user, roomId: null, protocol: null, lastChatRoom: 0, lastChatGlobal: 0 });
    }

    // ---------- Obrolan umum (public chat, "global") ----------
    pushGlobalChat(msg) {
        this.globalChat.push(msg);
        if (this.globalChat.length > CHAT_MAX) this.globalChat = this.globalChat.slice(-CHAT_MAX);
    }

    broadcastPresence() {
        const count = this.globalSubs.size;
        const proto = new PbWriter().varintField(1, count).result();
        for (const ws of this.globalSubs) {
            const u = this.sockets.get(ws);
            if (!u) continue;
            if (u.protocol === "proto") this.sendProto(ws, "presence", proto);
            else this.send(ws, { t: "presence", online: count });
        }
    }

    broadcastGlobalProto(type, payload) {
        for (const ws of this.globalSubs) {
            const u = this.sockets.get(ws);
            if (u && u.protocol === "proto") this.sendProto(ws, type, payload);
        }
    }

    broadcastGlobalJson(event) {
        for (const ws of this.globalSubs) {
            const u = this.sockets.get(ws);
            if (u && u.protocol !== "proto") this.send(ws, event);
        }
    }

    hasGlobalSub(ws) {
        return this.globalSubs.has(ws);
    }

    disconnect(ws) {
        this.leave(ws);
        this.sockets.delete(ws);
        if (this.globalSubs.delete(ws)) this.broadcastPresence();
    }

    leave(ws) {
        const u = this.sockets.get(ws);
        if (!u) return;
        for (const [pid, pending] of this.pendingJoins) if (pending.ws === ws) this.pendingJoins.delete(pid);
        if (!u.roomId) return;
        const room = this.rooms.get(u.roomId);
        if (room) {
            room.members.delete(u.user.id);
            if (u.protocol === "proto") {
                this.broadcastProto(room, "user_disconnected", new PbWriter().string(1, u.user.id).result(), ws);
                if (room.members.size === 0) {
                    this.rooms.delete(room.id);
                    this.byCode.delete(room.code);
                } else if (room.host === u.user.id) {
                    const oldest = room.memberList().sort((a, b) => a.joinedAt - b.joinedAt)[0];
                    room.host = oldest.id;
                    this.broadcastProto(room, "host_changed", new PbWriter().string(1, oldest.id).result(), null);
                }
            } else {
                this.broadcast(room, { t: "room.member", left: [u.user.id] }, ws);
                if (room.members.size === 0) {
                    this.rooms.delete(room.id);
                    this.byCode.delete(room.code);
                } else if (room.host === u.user.id) {
                    // Host pergi: anggota tertua menjadi host.
                    const oldest = room.memberList().sort((a, b) => a.joinedAt - b.joinedAt)[0];
                    room.host = oldest.id;
                    this.broadcast(room, { t: "room.hostChanged", host: oldest.id }, null);
                }
            }
        }
        u.roomId = null;
    }

    // ---------- Protobuf protocol (Utako Android/desktop client) ----------
    onProtoMessage(ws, bytes) {
        const env = pbDecodeEnvelope(bytes);
        switch (env.type) {
            case "client_capabilities": break;
            case "create_room": this.protoCreate(ws, pbParse(env.payload)); break;
            case "join_room": this.protoJoin(ws, pbParse(env.payload)); break;
            case "leave_room": this.leave(ws); break;
            case "room_settings": this.protoRoomSettings(ws, pbParse(env.payload)); break;
            case "room_end": this.protoRoomEnd(ws); break;
            case "room_new_code": this.protoRoomNewCode(ws); break;
            case "ping": this.protoPing(ws, pbParse(env.payload)); break;
            case "request_sync": this.protoSyncState(ws); break;
            case "playback_action": this.protoPlayback(ws, pbParse(env.payload)); break;
            case "buffer_ready": {
                const trackId = pbStr(pbParse(env.payload), 1);
                this.sendProto(ws, "buffer_complete", new PbWriter().string(1, trackId).result());
                break;
            }
            case "suggest_track": this.protoSuggest(ws, pbParse(env.payload)); break;
            case "approve_join": this.protoApproveJoin(ws, pbParse(env.payload)); break;
            case "reject_join": this.protoRejectJoin(ws, pbParse(env.payload)); break;
            case "approve_suggestion": this.protoDecideSuggestion(ws, pbParse(env.payload), true); break;
            case "reject_suggestion": this.protoDecideSuggestion(ws, pbParse(env.payload), false); break;
            case "kick_user": this.protoKick(ws, pbParse(env.payload)); break;
            case "chat_join": this.protoChatJoin(ws, pbParse(env.payload)); break;
            case "chat_leave": this.protoChatLeave(ws); break;
            case "chat_history": this.protoChatHistory(ws, pbParse(env.payload)); break;
            case "chat_send": this.protoChatSend(ws, pbParse(env.payload)); break;
            case "chat_delete": this.protoChatDelete(ws, pbParse(env.payload)); break;
            case "chat_edit": this.protoChatEdit(ws, pbParse(env.payload)); break;
            default: this.sendProtoError(ws, "bad_request", "Tipe pesan tidak dikenal.");
        }
    }

    protoCreate(ws, f) {
        const u = this.sockets.get(ws);
        if (!u) return;
        const clean = (s) => String(s || "").replace(/[\u0000-\u001f\u007f]/g, "").trim().slice(0, 40);
        const name = clean(pbStr(f, 1)) || clean(u.user.name) || "Tamu";
        u.user.name = name;
        const room = new Room(u.user, clean(pbStr(f, 2)) || name, false);
        this.rooms.set(room.id, room);
        this.byCode.set(room.code, room.id);
        u.roomId = room.id;
        this.sendProto(ws, "room_created", new PbWriter().string(1, room.code).string(2, room.id).string(3, room.id).string(4, room.title).result());
    }

    protoRoomSettings(ws, f) {
        const room = this.roomOf(ws);
        const u = this.sockets.get(ws);
        if (!room || !u) return;
        if (room.host !== u.user.id) { this.sendProtoError(ws, "forbidden", "Hanya host yang bisa mengubah pengaturan ruang."); return; }
        const name = String(pbStr(f, 1) || "").replace(/[\u0000-\u001f\u007f]/g, "").trim().slice(0, 40);
        if (name) room.title = name;
        if (f.some((x) => x.n === 2)) room.isPublic = pbBool(f, 2);
        if (f.some((x) => x.n === 3)) room.control = pbBool(f, 3) ? "all" : "host";
        if (f.some((x) => x.n === 4)) room.allowSuggest = pbBool(f, 4);
        this.broadcastProto(room, "room_updated", new PbWriter().string(1, room.title).bool(2, room.isPublic).bool(3, room.control === "all").bool(4, room.allowSuggest).result(), null);
        this.broadcast(room, { t: "room.settings", name: room.title, public: room.isPublic, control: room.control, allowSuggest: room.allowSuggest }, null);
    }

    protoRoomEnd(ws) {
        const room = this.roomOf(ws);
        const u = this.sockets.get(ws);
        if (!room || !u) return;
        if (room.host !== u.user.id) { this.sendProtoError(ws, "forbidden", "Hanya host yang bisa mengakhiri ruang."); return; }
        room.endedAt = now();
        this.broadcastProto(room, "room_ended", new PbWriter().string(1, "host").result(), null);
        this.broadcast(room, { t: "room.ended", reason: "host" }, null);
        this.rooms.delete(room.id);
        this.byCode.delete(room.code);
        for (const [sock] of this.sockets) {
            const su = this.sockets.get(sock);
            if (su && su.roomId === room.id) su.roomId = null;
        }
    }

    protoRoomNewCode(ws) {
        const room = this.roomOf(ws);
        const u = this.sockets.get(ws);
        if (!room || !u) return;
        if (room.host !== u.user.id) { this.sendProtoError(ws, "forbidden", "Hanya host yang bisa mengganti kode."); return; }
        let next = code();
        while (this.byCode.has(next)) next = code();
        this.byCode.delete(room.code);
        room.code = next;
        this.byCode.set(next, room.id);
        this.broadcastProto(room, "room_code_changed", new PbWriter().string(1, next).result(), null);
        this.broadcast(room, { t: "room.code", code: next }, null);
    }

    protoJoin(ws, f) {
        const u = this.sockets.get(ws);
        if (!u) return;
        const code = pbStr(f, 1).trim().toUpperCase();
        const clean = (s) => String(s || "").replace(/[\u0000-\u001f\u007f]/g, "").trim().slice(0, 40);
        const name = clean(pbStr(f, 2)) || clean(u.user.name) || "Tamu";
        if (!/^[A-Z0-9]{8}$/.test(code)) { this.sendProtoError(ws, "bad_request", "Kode ruang harus 8 huruf atau angka."); return; }
        const roomId = this.byCode.get(code);
        const room = roomId ? this.rooms.get(roomId) : null;
        if (!room || room.endedAt) { this.sendProtoError(ws, "not_found", "Ruang tidak ditemukan."); return; }
        if (room.members.size >= 10) { this.sendProtoError(ws, "full", "Ruang ini sudah penuh."); return; }
        u.user.name = name;
        if (u.roomId) this.leave(ws);
        const hostWs = this.socketOfUser(room.host);
        if (!hostWs || this.sockets.get(hostWs).protocol !== "proto") {
            this.sendProtoError(ws, "not_found", "Host ruangan sedang tidak tersambung.");
            return;
        }
        this.pendingJoins.set(u.user.id, { ws, code, name });
        this.sendProto(hostWs, "join_request", new PbWriter().string(1, u.user.id).string(2, name).result());
    }

    protoApproveJoin(ws, f) {
        const room = this.roomOf(ws);
        const u = this.sockets.get(ws);
        if (!room || room.host !== u.user.id) { this.sendProtoError(ws, "forbidden", "Hanya host yang bisa menyetujui permintaan gabung."); return; }
        const id = pbStr(f, 1);
        const pending = this.pendingJoins.get(id);
        if (!pending || pending.code !== room.code) { this.sendProtoError(ws, "not_found", "Permintaan gabung tidak ditemukan."); return; }
        this.pendingJoins.delete(id);
        const guestWs = pending.ws;
        const gu = this.sockets.get(guestWs);
        if (!gu) return;
        gu.user.name = pending.name;
        if (gu.roomId) this.leave(guestWs);
        room.members.set(gu.user.id, { id: gu.user.id, name: gu.user.name, avatar: gu.user.avatar, joinedAt: now(), muted: false });
        gu.roomId = room.id;
        const payload = new PbWriter()
            .string(1, room.code).string(2, gu.user.id).string(3, gu.user.id)
            .bytes(4, this.protoRoomPayload(room)).result();
        this.sendProto(guestWs, "join_approved", payload);
        this.broadcastProto(room, "user_joined", new PbWriter().string(1, gu.user.id).string(2, gu.user.name).result(), guestWs);
        // Riwayat obrolan ruang langsung tersampaikan lagi setelah bergabung.
        this.sendProto(guestWs, "chat_history", pbChatHistory("room", room.chat, gu.user.id));
    }

    protoRejectJoin(ws, f) {
        const room = this.roomOf(ws);
        const u = this.sockets.get(ws);
        if (!room || room.host !== u.user.id) return;
        const id = pbStr(f, 1);
        const pending = this.pendingJoins.get(id);
        if (!pending) return;
        this.pendingJoins.delete(id);
        this.sendProto(pending.ws, "join_rejected", new PbWriter().string(1, "Permintaan gabung ditolak.").result());
    }

    protoPing(ws, f) {
        const t = pbNum(f, 1), seq = pbNum(f, 2), stamp = now();
        this.sendProto(ws, "pong", new PbWriter().varintField(1, t).varintField(2, stamp).varintField(3, stamp).varintField(4, seq).result());
    }

    protoRoomPayload(room) {
        const w = new PbWriter().string(1, room.code).string(2, room.host);
        for (const m of room.members.values()) w.message(3, (u) => u.string(1, m.id).string(2, m.name));
        if (room.track) w.bytes(4, pbTrack(room.track));
        w.bool(5, room.play.playing).varintField(6, room.play.pos).varintField(7, room.play.updatedAt)
            .float(8, room.volume).varintField(10, room.revision);
        for (const song of room.queue) w.bytes(9, pbTrack(song));
        w.string(11, room.title).bool(12, room.isPublic).bool(13, room.control === "all").bool(14, room.allowSuggest);
        return w.result();
    }

    protoSyncState(ws) {
        const room = this.roomOf(ws);
        if (!room) return;
        const w = new PbWriter();
        if (room.track) w.bytes(1, pbTrack(room.track));
        w.bool(2, room.play.playing).varintField(3, room.play.pos).varintField(4, room.play.updatedAt)
            .float(6, room.volume).varintField(7, room.revision);
        for (const song of room.queue) w.bytes(5, pbTrack(song));
        this.sendProto(ws, "sync_state", w.result());
    }

    protoTrackList(f, n) {
        return pbRepeated(f, n).map(decodePbTrackFields).filter(validSong);
    }

    protoPlayback(ws, f) {
        const u = this.sockets.get(ws);
        const room = this.roomOf(ws);
        if (!room || !u) return;
        if (room.control !== "all" && room.host !== u.user.id) {
            this.sendProtoError(ws, "forbidden", "Hanya host yang mengatur pemutaran.");
            return;
        }
        const action = pbStr(f, 1), trackId = pbStr(f, 2), at = pbNum(f, 3);
        if (!action) return;
        const trackBytes = pbBytes(f, 4);
        if (action === "change_track") {
            if (!trackBytes) return;
            const track = decodePbTrack(trackBytes);
            if (!validSong(track)) { this.sendProtoError(ws, "bad_request", "Lagu tidak valid."); return; }
            room.track = track;
            room.play.currentId = track.id;
            room.play.pos = at;
            room.play.updatedAt = now();
            room.play.playing = false;
            room.queue = this.protoTrackList(f, 6);
        } else if (action === "sync_queue") {
            room.queue = this.protoTrackList(f, 6);
        } else if (action === "queue_clear") {
            room.queue = [];
        } else if (action === "queue_add") {
            if (trackBytes) {
                const song = decodePbTrack(trackBytes);
                if (validSong(song)) {
                    if (pbBool(f, 5)) room.queue.unshift(song); else room.queue.push(song);
                    room.queue = room.queue.slice(0, MAX_QUEUE);
                }
            }
        } else if (action === "set_volume") {
            const v = pbFloat(f, 8, room.volume);
            if (Number.isFinite(v)) room.volume = Math.min(1, Math.max(0, v));
        } else if (action === "play" || action === "pause" || action === "seek") {
            if (trackId && room.track && trackId !== room.track.id) return;
            room.play.pos = at;
            room.play.updatedAt = now();
            if (action !== "seek") room.play.playing = action === "play";
        } else {
            return;
        }
        room.revision += 1;
        const out = new PbWriter().string(1, action).string(2, trackId).varintField(3, at);
        if (trackBytes) out.bytes(4, trackBytes);
        if (pbBool(f, 5)) out.bool(5, true);
        if (["change_track", "sync_queue", "queue_add", "queue_clear"].includes(action)) {
            for (const song of room.queue) out.bytes(6, pbTrack(song));
        }
        if (action === "set_volume") out.float(8, room.volume);
        out.varintField(9, room.play.updatedAt).varintField(10, room.revision);
        this.broadcastProto(room, "playback_action", out.result(), ws);
    }

    protoQueueAdd(ws, room, song) {
        room.queue.push(song);
        room.queue = room.queue.slice(-MAX_QUEUE);
        room.revision += 1;
        const w = new PbWriter().string(1, "queue_add").string(2, room.track ? room.track.id : "").varintField(3, room.play.pos)
            .bytes(4, pbTrack(song)).bool(5, true);
        for (const q of room.queue) w.bytes(6, pbTrack(q));
        w.varintField(9, room.play.updatedAt).varintField(10, room.revision);
        this.sendProto(ws, "playback_action", w.result());
    }

    protoSuggest(ws, f) {
        const u = this.sockets.get(ws);
        const room = this.roomOf(ws);
        if (!u || !room) return;
        if (room.host === u.user.id) return;
        const trackBytes = pbBytes(f, 1);
        if (!trackBytes) return;
        const song = decodePbTrack(trackBytes);
        if (!validSong(song)) { this.sendProtoError(ws, "bad_request", "Pilih lagu YouTube online yang valid."); return; }
        const sid = id();
        room.suggestions.set(sid, { id: sid, userId: u.user.id, userName: u.user.name, song, status: "pending", createdAt: now() });
        const hostWs = this.socketOfUser(room.host);
        if (hostWs && this.sockets.get(hostWs).protocol === "proto") {
            this.sendProto(hostWs, "suggestion_received", new PbWriter().string(1, sid).string(2, u.user.id).string(3, u.user.name).bytes(4, trackBytes).result());
        }
    }

    protoDecideSuggestion(ws, f, approve) {
        const room = this.roomOf(ws);
        const u = this.sockets.get(ws);
        if (!room || !u || room.host !== u.user.id) return;
        const sid = pbStr(f, 1);
        const sug = room.suggestions.get(sid);
        if (!sug) { this.sendProtoError(ws, "not_found", "Usulan tidak ditemukan."); return; }
        room.suggestions.delete(sid);
        this.sendProto(ws, approve ? "suggestion_approved" : "suggestion_rejected", new PbWriter().string(1, sid).result());
        if (approve) this.protoQueueAdd(ws, room, sug.song);
    }

    protoKick(ws, f) {
        const room = this.roomOf(ws);
        const u = this.sockets.get(ws);
        if (!room || !u || room.host !== u.user.id) { this.sendProtoError(ws, "forbidden", "Hanya host yang bisa mengeluarkan anggota."); return; }
        const targetId = pbStr(f, 1);
        if (!targetId || targetId === u.user.id) return;
        const targetWs = this.socketOfUser(targetId);
        if (!targetWs) return;
        this.sendProto(targetWs, "kicked", new PbWriter().string(1, pbStr(f, 2) || "blocked_by_host").result());
        room.members.delete(targetId);
        const tu = this.sockets.get(targetWs);
        if (tu) tu.roomId = null;
        this.broadcastProto(room, "user_left", new PbWriter().string(1, targetId).result(), targetWs);
    }

    // ---------- Protobuf obrolan ----------
    protoChatJoin(ws, f) {
        const u = this.sockets.get(ws);
        if (!u) return;
        const channel = pbStr(f, 1) || "global";
        if (channel !== "global") { this.sendProtoError(ws, "bad_request", "Kanal obrolan tidak dikenal."); return; }
        this.globalSubs.add(ws);
        this.sendProto(ws, "chat_history", pbChatHistory("global", this.globalChat, u.user.id));
        this.broadcastPresence();
    }

    protoChatLeave(ws) {
        if (this.globalSubs.delete(ws)) this.broadcastPresence();
    }

    protoChatHistory(ws, f) {
        const u = this.sockets.get(ws);
        if (!u) return;
        const channel = pbStr(f, 1) || (u.roomId ? "room" : "global");
        if (channel === "global") {
            if (!this.globalSubs.has(ws)) { this.sendProtoError(ws, "forbidden", "Gabung obrolan umum dulu."); return; }
            this.sendProto(ws, "chat_history", pbChatHistory("global", this.globalChat, u.user.id));
        } else {
            const room = this.roomOf(ws);
            if (!room) { this.sendProtoError(ws, "not_found", "Tidak berada di ruangan."); return; }
            this.sendProto(ws, "chat_history", pbChatHistory("room", room.chat, u.user.id));
        }
    }

    protoChatSend(ws, f) {
        const u = this.sockets.get(ws);
        if (!u) return;
        const channel = pbStr(f, 3) || (u.roomId ? "room" : "global");
        const text = cleanChatText(pbStr(f, 1));
        if (!text) { this.sendProtoError(ws, "bad_request", "Pesan harus 1–300 karakter."); return; }
        const replyId = pbStr(f, 4);
        const t = now();
        if (channel === "global") {
            if (!this.globalSubs.has(ws)) { this.sendProtoError(ws, "forbidden", "Gabung obrolan umum dulu."); return; }
            if (t - (u.lastChatGlobal || 0) < CHAT_GLOBAL_GAP_MS) { this.sendProtoError(ws, "slow_mode", "Terlalu cepat. Tunggu beberapa detik."); return; }
            u.lastChatGlobal = t;
            const reply = replyId ? this.globalChat.find((m) => m.id === replyId) : null;
            const msg = { id: id(), userId: u.user.id, userName: u.user.name, text, ts: t };
            if (reply) msg.reply = { id: reply.id, userName: reply.userName, text: cleanChatQuote(reply.text) };
            this.pushGlobalChat(msg);
            this.broadcastGlobalProto("chat_message", pbChatMsg(msg));
            this.broadcastGlobalJson({ t: "chat.msg", ch: "global", ...msg });
            return;
        }
        const room = this.roomOf(ws);
        if (!room) { this.sendProtoError(ws, "not_found", "Tidak berada di ruangan."); return; }
        if (t - (u.lastChatRoom || 0) < CHAT_ROOM_GAP_MS) { this.sendProtoError(ws, "slow_mode", "Terlalu cepat. Tunggu sebentar."); return; }
        u.lastChatRoom = t;
        const reply = replyId ? room.chat.find((m) => m.id === replyId) : null;
        const msg = { id: id(), userId: u.user.id, userName: u.user.name, text, ts: t };
        if (reply) msg.reply = { id: reply.id, userName: reply.userName, text: cleanChatQuote(reply.text) };
        room.chat.push(msg);
        if (room.chat.length > CHAT_MAX) room.chat = room.chat.slice(-CHAT_MAX);
        this.broadcastProto(room, "chat_message", pbChatMsg(msg), null);
        this.broadcast(room, { t: "room.chat.msg", ...msg }, null);
    }

    protoChatEdit(ws, f) {
        const u = this.sockets.get(ws);
        if (!u) return;
        const channel = pbStr(f, 3) || (u.roomId ? "room" : "global");
        const id = pbStr(f, 1);
        const text = cleanChatText(pbStr(f, 2));
        if (!id) return;
        if (!text) { this.sendProtoError(ws, "bad_request", "Pesan harus 1–300 karakter."); return; }
        const list = channel === "global" ? (this.globalSubs.has(ws) ? this.globalChat : null) : (this.roomOf(ws) || {}).chat;
        if (!list) { this.sendProtoError(ws, channel === "global" ? "forbidden" : "not_found", "Tidak berada di ruangan."); return; }
        const at = list.findIndex((m) => m.id === id);
        if (at < 0) { this.sendProtoError(ws, "not_found", "Pesan tidak ditemukan."); return; }
        if (list[at].userId !== u.user.id) { this.sendProtoError(ws, "not_yours", "Kamu hanya bisa mengedit pesan sendiri."); return; }
        if (now() - list[at].ts > 60 * 60 * 1000) { this.sendProtoError(ws, "edit_late", "Pesan hanya bisa diedit dalam 1 jam."); return; }
        const edited = now();
        const msg = list[at];
        msg.text = text;
        msg.edited = edited;
        const quote = cleanChatQuote(text);
        for (const m of list) if (m.reply && m.reply.id === id) m.reply.text = quote;
        if (channel === "global") {
            this.broadcastGlobalProto("chat_edited", new PbWriter().string(1, id).string(2, text).varintField(3, edited).result());
            this.broadcastGlobalJson({ t: "chat.edited", ch: "global", id, text, edited });
        } else {
            const room = this.roomOf(ws);
            this.broadcastProto(room, "chat_edited", new PbWriter().string(1, id).string(2, text).varintField(3, edited).result(), null);
            this.broadcast(room, { t: "room.chat.edited", id, text, edited }, null);
        }
    }

    protoChatDelete(ws, f) {
        const u = this.sockets.get(ws);
        if (!u) return;
        const targetId = pbStr(f, 1);
        const channel = pbStr(f, 2) || (u.roomId ? "room" : "global");
        if (!targetId) return;
        if (channel === "global") {
            if (!this.globalSubs.has(ws)) return;
            const at = this.globalChat.findIndex((m) => m.id === targetId);
            if (at < 0) { this.sendProtoError(ws, "not_found", "Pesan tidak ditemukan."); return; }
            if (this.globalChat[at].userId !== u.user.id) { this.sendProtoError(ws, "forbidden", "Hanya penulis yang bisa menghapus pesan."); return; }
            this.globalChat.splice(at, 1);
            this.broadcastGlobalProto("chat_deleted", new PbWriter().string(1, targetId).string(2, "global").result());
            this.broadcastGlobalJson({ t: "chat.deleted", ch: "global", id: targetId });
            return;
        }
        const room = this.roomOf(ws);
        if (!room) return;
        const at = room.chat.findIndex((m) => m.id === targetId);
        if (at < 0) { this.sendProtoError(ws, "not_found", "Pesan tidak ditemukan."); return; }
        if (room.chat[at].userId !== u.user.id && room.host !== u.user.id) { this.sendProtoError(ws, "forbidden", "Hanya penulis atau host yang bisa menghapus pesan."); return; }
        room.chat.splice(at, 1);
        this.broadcastProto(room, "chat_deleted", new PbWriter().string(1, targetId).string(2, "room").result(), null);
        this.broadcast(room, { t: "room.chat.deleted", id: targetId }, null);
    }

    async onMessage(ws, msg) {
        if (!ws.user) {
            this.sendError(ws, "unauthorized", "Masuk dulu.");
            return;
        }

        switch (msg.t) {
            case "room.create":
                await this.createRoom(ws, msg);
                break;
            case "room.join":
                await this.joinRoom(ws, msg.code);
                break;
            case "room.leave":
                this.leave(ws);
                break;
            case "room.end":
                await this.endRoom(ws);
                break;
            case "room.kick":
                await this.kick(ws, msg.userId);
                break;
            case "room.settings":
                await this.settings(ws, msg);
                break;
            case "room.code":
                await this.regenCode(ws);
                break;
            case "play.state":
                await this.playState(ws, msg);
                break;
            case "room.suggest":
                await this.suggest(ws, msg.song);
                break;
            case "room.decide":
                await this.decide(ws, msg.id, msg.approve);
                break;
            case "chat.sub":
                await this.jsonChatSub(ws, msg.ch);
                break;
            case "chat.unsub":
                await this.jsonChatUnsub(ws, msg.ch);
                break;
            case "chat.history":
                await this.jsonChatHistory(ws, msg.ch);
                break;
            case "chat.send":
                await this.chatSend(ws, msg.text, msg.ch);
                break;
            case "ping":
                sendFrame(ws, Buffer.isBuffer(msg.p) ? msg.p : "", 10);
                break;
            case "pong":
                break;
            default:
                this.sendError(ws, "bad_request", "Tipe pesan tidak dikenal.");
        }
    }

    async createRoom(ws, msg) {
        const user = ws.user;
        const room = new Room(user, msg.name, msg.public);
        room.control = msg.control === "all" ? "all" : "host";
        room.allowSuggest = Boolean(msg.allowSuggest);
        this.rooms.set(room.id, room);
        this.byCode.set(room.code, room.id);
        this.sockets.get(ws).roomId = room.id;

        this.send(ws, {
            t: "room.created",
            id: room.id,
            code: room.code,
            name: room.title,
            public: room.isPublic,
            control: room.control,
            allowSuggest: room.allowSuggest,
        });
        this.broadcast(room, { t: "room.member", joined: [room.members.get(user.id)] }, ws);
    }

    async joinRoom(ws, code) {
        if (typeof code !== "string") {
            this.sendError(ws, "bad_request", "Kode ruang diperlukan.");
            return;
        }
        code = code.trim().toUpperCase();
        if (!/^[A-Z0-9]{8}$/.test(code)) {
            this.sendError(ws, "bad_request", "Kode ruang harus 8 huruf atau angka.");
            return;
        }
        const roomId = this.byCode.get(code);
        if (!roomId) {
            this.sendError(ws, "not_found", "Ruang tidak ditemukan.");
            return;
        }
        const room = this.rooms.get(roomId);
        if (!room || room.endedAt) {
            this.sendError(ws, "room_ended", "Ruang telah berakhir.");
            return;
        }

        this.leave(ws);
        room.members.set(ws.user.id, {
            id: ws.user.id,
            name: ws.user.name,
            avatar: ws.user.avatar,
            joinedAt: now(),
            muted: false,
        });
        this.sockets.get(ws).roomId = room.id;

        this.send(ws, { t: "room.joined", room: room.snapshot() });
        this.broadcast(
            room,
            { t: "room.member", joined: [room.members.get(ws.user.id)] },
            ws,
        );
    }

    async endRoom(ws) {
        const room = this.roomOf(ws);
        if (!room) return;
        if (room.host !== ws.user.id) {
            this.sendError(ws, "forbidden", "Hanya host yang bisa mengakhiri ruang.");
            return;
        }
        room.endedAt = now();
        this.broadcast(room, { t: "room.ended", reason: "host" }, null);
        this.rooms.delete(room.id);
        this.byCode.delete(room.code);
        for (const [sock] of this.sockets) {
            const u = this.sockets.get(sock);
            if (u && u.roomId === room.id) {
                u.roomId = null;
                try { sock.destroy(); } catch (_) {}
            }
        }
    }

    async kick(ws, targetId) {
        const room = this.roomOf(ws);
        if (!room || room.host !== ws.user.id) {
            this.sendError(ws, "forbidden", "Hanya host yang bisa mengeluarkan anggota.");
            return;
        }
        if (!targetId || targetId === ws.user.id) return;
        const member = room.members.get(targetId);
        if (!member) return;

        room.members.delete(targetId);
        for (const [sock] of this.sockets) {
            const u = this.sockets.get(sock);
            if (u && u.user.id === targetId) {
                this.send(sock, {
                    t: "room.kicked",
                    by: ws.user.id,
                    until: now() + 10 * 60 * 1000,
                });
                try { sock.destroy(); } catch (_) {}
                u.roomId = null;
            }
        }
        this.broadcast(room, { t: "room.member", left: [targetId] }, null);
    }

    async settings(ws, msg) {
        const room = this.roomOf(ws);
        if (!room || room.host !== ws.user.id) {
            this.sendError(ws, "forbidden", "Hanya host yang bisa mengubah pengaturan ruang.");
            return;
        }
        if (typeof msg.name === "string") room.title = msg.name.slice(0, 200);
        if (typeof msg.public === "boolean") room.isPublic = msg.public;
        if (msg.control === "all" || msg.control === "host") room.control = msg.control;
        if (typeof msg.allowSuggest === "boolean") room.allowSuggest = msg.allowSuggest;

        this.broadcast(
            room,
            {
                t: "room.settings",
                name: room.title,
                public: room.isPublic,
                control: room.control,
                allowSuggest: room.allowSuggest,
            },
            null,
        );
    }

    async regenCode(ws) {
        const room = this.roomOf(ws);
        if (!room || room.host !== ws.user.id) {
            this.sendError(ws, "forbidden", "Hanya host yang bisa mengganti kode.");
            return;
        }
        let next = code();
        while (this.byCode.has(next)) next = code();
        this.byCode.delete(room.code);
        room.code = next;
        this.byCode.set(next, room.id);
        this.broadcast(room, { t: "room.code", code: next }, null);
    }

    async playState(ws, msg) {
        const room = this.roomOf(ws);
        if (!room) return;
        if (
            room.control !== "all" &&
            room.host !== ws.user.id
        ) {
            this.sendError(ws, "forbidden", "Hanya host yang mengatur pemutaran.");
            return;
        }

        if (msg.song && !validSong(msg.song)) {
            this.sendError(ws, "bad_request", "Lagu tidak valid.");
            return;
        }
        if (msg.queue && !Array.isArray(msg.queue)) {
            this.sendError(ws, "bad_request", "Antrean tidak valid.");
            return;
        }

        const play = {
            currentId: msg.song ? msg.song.id : room.play.currentId,
            index: typeof msg.index === "number" ? msg.index : room.play.index,
            pos: typeof msg.pos === "number" ? Math.max(0, msg.pos) : room.play.pos,
            updatedAt: now(),
            playing: Boolean(msg.playing),
        };
        if (msg.queue) {
            room.queue = msg.queue.slice(0, MAX_QUEUE).filter(validSong);
        }
        room.play = play;

        this.broadcast(
            room,
            { t: "play.state", song: msg.song || null, index: play.index, pos: play.pos, playing: play.playing, queue: room.queue },
            ws,
        );
    }

    async suggest(ws, song) {
        const room = this.roomOf(ws);
        if (!room) return;
        if (!room.allowSuggest) {
            this.sendError(ws, "suggest_off", "Host mematikan permintaan lagu.");
            return;
        }
        if (!validSong(song)) {
            this.sendError(ws, "bad_request", "Pilih lagu YouTube online yang valid.");
            return;
        }

        const sug = {
            id: id(),
            userId: ws.user.id,
            userName: ws.user.name,
            song,
            status: "pending",
            createdAt: now(),
        };
        room.suggestions.set(sug.id, sug);

        this.broadcast(room, { t: "room.suggestion", ...sug }, null);

        if (room.allowSuggest) {
            // Auto-approve: masukkan langsung ke antrean.
            sug.status = "approved";
            room.queue.push(sug.song);
            if (room.queue.length > MAX_QUEUE) room.queue = room.queue.slice(-MAX_QUEUE);
            this.broadcast(room, { t: "room.suggestion.result", id: sug.id, accepted: true }, null);
            this.broadcast(
                room,
                { t: "room.queue.add", song: sug.song, index: room.queue.length - 1 },
                null,
            );
        }
    }

    async decide(ws, suggestionId, approve) {
        const room = this.roomOf(ws);
        if (!room || room.host !== ws.user.id) {
            this.sendError(ws, "forbidden", "Hanya host yang bisa menyetujui permintaan.");
            return;
        }
        const sug = room.suggestions.get(suggestionId);
        if (!sug) {
            this.sendError(ws, "not_found", "Permintaan tidak ditemukan.");
            return;
        }
        const accepted = Boolean(approve);
        sug.status = accepted ? "approved" : "rejected";

        this.broadcast(room, { t: "room.suggestion.result", id: suggestionId, accepted }, null);

        if (accepted) {
            room.queue.push(sug.song);
            if (room.queue.length > MAX_QUEUE) room.queue = room.queue.slice(-MAX_QUEUE);
            this.broadcast(
                room,
                { t: "room.queue.add", song: sug.song, index: room.queue.length - 1 },
                null,
            );
        }
    }

    async jsonChatSub(ws, ch) {
        if (ch !== "global") return;
        this.globalSubs.add(ws);
        this.send(ws, { t: "chat.history", ch: "global", msgs: this.globalChat.slice(-CHAT_MAX) });
        this.broadcastPresence();
    }

    async jsonChatUnsub(ws, ch) {
        if (ch === "global" && this.globalSubs.delete(ws)) this.broadcastPresence();
    }

    async jsonChatHistory(ws, ch) {
        if (ch === "global") {
            if (!this.globalSubs.has(ws)) { this.sendError(ws, "forbidden", "Gabung obrolan umum dulu."); return; }
            this.send(ws, { t: "chat.history", ch: "global", msgs: this.globalChat.slice(-CHAT_MAX) });
            return;
        }
        const room = this.roomOf(ws);
        if (room) this.send(ws, { t: "chat.history", ch: `room:${room.id}`, msgs: room.chat.slice(-CHAT_MAX) });
    }

    async chatSend(ws, text, ch) {
        const u = this.sockets.get(ws);
        if (!u) return;
        const clean = cleanChatText(text);
        if (!clean) {
            this.sendError(ws, "bad_request", "Pesan harus 1–300 karakter.");
            return;
        }
        const t = now();
        if (ch === "global") {
            if (!this.globalSubs.has(ws)) { this.sendError(ws, "forbidden", "Gabung obrolan umum dulu."); return; }
            if (t - (u.lastChatGlobal || 0) < CHAT_GLOBAL_GAP_MS) { this.sendError(ws, "slow_mode", "Terlalu cepat. Tunggu beberapa detik."); return; }
            u.lastChatGlobal = t;
            const msg = { id: id(), userId: u.user.id, userName: u.user.name, text: clean, ts: t };
            this.pushGlobalChat(msg);
            this.broadcastGlobalJson({ t: "chat.msg", ch: "global", ...msg });
            this.broadcastGlobalProto("chat_message", pbChatMsg(msg));
            return;
        }
        const room = this.roomOf(ws);
        if (!room) return;
        if (t - (u.lastChatRoom || 0) < CHAT_ROOM_GAP_MS) { this.sendError(ws, "slow_mode", "Terlalu cepat. Tunggu sebentar."); return; }
        u.lastChatRoom = t;
        const msg = {
            id: id(),
            userId: u.user.id,
            userName: u.user.name,
            text: clean,
            ts: t,
        };
        room.chat.push(msg);
        if (room.chat.length > CHAT_MAX) room.chat = room.chat.slice(-CHAT_MAX);
        this.broadcast(room, { t: "room.chat.msg", ...msg }, null);
        this.broadcastProto(room, "chat_message", pbChatMsg(msg), null);
    }
}

function unmask(key, payload) {
    const out = Buffer.allocUnsafe(payload.length);
    for (let i = 0; i < payload.length; i++) out[i] = payload[i] ^ key[i % 4];
    return out;
}

function sendFrame(socket, payload, opcode) {
    const data = Buffer.isBuffer(payload) ? payload : Buffer.from(String(payload), "utf8");
    const header = Buffer.alloc(2);
    header[0] = 0x80 | opcode;
    let len;
    if (data.length < 126) {
        header[1] = data.length;
        len = Buffer.alloc(0);
    } else if (data.length < 65536) {
        header[1] = 126;
        len = Buffer.allocUnsafe(2);
        len.writeUInt16BE(data.length);
    } else {
        header[1] = 127;
        len = Buffer.allocUnsafe(8);
        len.writeBigUInt64Big(BigInt(data.length));
    }
    socket.write(Buffer.concat([header, len, data]));
}

function closeSocket(socket, code = 1000) {
    const payload = Buffer.allocUnsafe(2);
    payload.writeUInt16BE(code);
    try {
        sendFrame(socket, payload, 8);
    } catch (_) {}
    try { socket.end(); } catch (_) {}
}

function setupSocket(socket, server) {
    socket._buf = Buffer.alloc(0);
    socket._frame = null;
    socket._msg = null;

    socket.on("data", (chunk) => {
        socket._buf = Buffer.concat([socket._buf, chunk]);
        drain(socket, server);
    });
    socket.on("end", () => closeSocket(socket, 1000));
    socket.on("error", () => closeSocket(socket, 1006));
    socket.on("close", () => server.disconnect(socket));
}

function drain(socket, server) {
    while (true) {
        if (!socket._frame) {
            if (socket._buf.length < 2) return;
            const b0 = socket._buf[0];
            const b1 = socket._buf[1];
            const fin = (b0 & 0x80) !== 0;
            const opcode = b0 & 0x0f;
            const mask = (b1 & 0x80) !== 0;
            const len = b1 & 0x7f;
            socket._frame = { fin, opcode, mask, len, needExtra: 0 };
            socket._buf = socket._buf.subarray(2);
        }

        const f = socket._frame;
        if (!f.finalized) {
            if (f.len === 126) {
                if (socket._buf.length < 2) return;
                f.finalLen = socket._buf.readUInt16BE(0);
                f.headerEnd = 2;
            } else if (f.len === 127) {
                if (socket._buf.length < 8) return;
                f.finalLen = Number(socket._buf.readBigUInt64BE(0));
                f.headerEnd = 8;
            } else {
                f.finalLen = f.len;
                f.headerEnd = 0;
            }
            f.finalized = true;
        }
        const keyOffset = f.headerEnd + (f.mask ? 4 : 0);
        const end = keyOffset + f.finalLen;
        if (socket._buf.length < end) return;

        let payload = socket._buf.subarray(f.headerEnd, keyOffset);
        if (f.mask) {
            const key = socket._buf.subarray(f.headerEnd, keyOffset);
            payload = socket._buf.subarray(keyOffset, end);
            payload = unmask(key, payload);
        }
        if (f.finalized && f.finalLen > MAX_FRAME) {
            socket._frame = null;
            closeSocket(socket, 1009);
            return;
        }
        socket._buf = socket._buf.subarray(end);
        socket._frame = null;

        if (f.opcode === 8) {
            closeSocket(socket, payload.length >= 2 ? payload.readUInt16BE(0) : 1000);
            return;
        }
        if (f.opcode === 9) {
            sendFrame(socket, payload, 10);
            continue;
        }
        if (f.opcode === 10) continue;

        if (f.opcode === 1 || f.opcode === 2 || f.opcode === 0) {
            if (!socket._msg) socket._msg = { opcode: f.opcode, chunks: [] };
            socket._msg.chunks.push(payload);
            if (f.fin) {
                const data = Buffer.concat(socket._msg.chunks);
                const opcode = socket._msg.opcode;
                socket._msg = null;
                const state = server.sockets.get(socket);
                if (opcode === 1) {
                    if (state && !state.protocol) {
                        state.protocol = "json";
                        server.send(socket, { t: "welcome", id: state.user.id, name: state.user.name });
                    }
                    try {
                        const msg = JSON.parse(data.toString("utf8"));
                        if (!msg || typeof msg !== "object" || typeof msg.t !== "string") throw new Error("bad message");
                        void server.onMessage(socket, msg);
                    } catch (_) {
                        server.sendError(socket, "bad_request", "Pesan WebSocket tidak valid.");
                    }
                } else {
                    if (state && !state.protocol) {
                        state.protocol = "proto";
                        server.sendProto(socket, "server_capabilities", new PbWriter().bool(1, true).bool(5, true).result());
                    }
                    try {
                        server.onProtoMessage(socket, data);
                    } catch (_) {
                        server.sendProtoError(socket, "bad_request", "Pesan WebSocket tidak valid.");
                    }
                }
            }
            continue;
        }

        closeSocket(socket, 1003);
        return;
    }
}

function upgradeWebSocket(req, socket, head, server) {
    const url = new URL(req.url, `http://${req.headers.host || "localhost"}`);
    if (url.pathname !== "/v1/live" && url.pathname !== "/live") {
        closeSocket(socket, 1000);
        return;
    }

    socket.pause();
    server.handleConnect(socket, req).then(() => {
        const key = req.headers["sec-websocket-key"];
        const accept = crypto
            .createHash("sha1")
            .update(key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11")
            .digest("base64");
        socket.write(
            `HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: ${accept}\r\n\r\n`,
        );
        socket.resume();
        setupSocket(socket, server);
    }).catch(() => {
        closeSocket(socket, 4001);
    });
}

const httpServer = http.createServer(async (req, res) => {
    const url = new URL(req.url, `http://${req.headers.host || "localhost"}`);
    res.setHeader("Content-Type", "application/json");
    res.setHeader("Access-Control-Allow-Origin", "*");

    if (req.method === "GET" && url.pathname === "/health") {
        res.end(JSON.stringify({ ok: true }));
        return;
    }

    if (req.method === "GET" && url.pathname === "/rooms") {
        const token =
            (req.headers.authorization || "").replace(/^Bearer\s+/i, "") ||
            url.searchParams.get("token") ||
            "";
        let user = null;
        if (token) {
            try { user = await resolveUser({ headers: req.headers, url: req.url }); } catch (_) {}
        }
        const list = [];
        for (const room of server.rooms.values()) {
            if (room.endedAt) continue;
            if (!room.isPublic && user && !room.members.has(user.id)) continue;
            if (!room.isPublic && !user) continue;
            list.push({
                id: room.id,
                code: room.code,
                host: room.host,
                title: room.title,
                isPublic: room.isPublic,
                members: room.memberList().length,
                createdAt: room.createdAt,
            });
        }
        list.sort((a, b) => b.createdAt - a.createdAt);
        res.end(JSON.stringify({ rooms: list }));
        return;
    }

    res.statusCode = 404;
    res.end(JSON.stringify({ error: "not_found" }));
});

const server = new LiveServer();
httpServer.on("upgrade", (req, socket, head) =>
    upgradeWebSocket(req, socket, head, server),
);

const HOST = process.env.HOST || "0.0.0.0";
httpServer.listen(PORT, HOST, () => {
    console.log(`Dengar Bersama WebSocket berjalan di ws://localhost:${PORT}/v1/live`);
    if (HOST === "0.0.0.0" || HOST === "::") {
        for (const list of Object.values(os.networkInterfaces())) {
            for (const net of list || []) {
                if (net.family === "IPv4" && !net.internal) console.log(`  LAN: ws://${net.address}:${PORT}/v1/live`);
            }
        }
    }
});
