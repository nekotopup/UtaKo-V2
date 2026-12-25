#!/usr/bin/env node
"use strict";

/*
 * WebSocket "Dengar Bersama" seperti Auvalys (/v1/live).
 * Protokol JSON sederhana di atas WebSocket; state ruang tetap di memori.
 * Jalankan: node server/live.js
 *   PORT=8787 SUPABASE_URL=... SUPABASE_ANON_KEY=... ALLOW_ANON=false node server/live.js
 */

const http = require("http");
const crypto = require("crypto");
const fs = require("fs");

const PORT = Number(process.env.PORT || 8787);
const SUPABASE_URL = process.env.SUPABASE_URL;
const SUPABASE_ANON_KEY = process.env.SUPABASE_ANON_KEY;
const ALLOW_ANON = process.env.ALLOW_ANON === "true";
const MAX_FRAME = 1 << 20; // 1 MiB
const MAX_QUEUE = 100;
const DAY_MS = 86_400_000;
const CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

const VIDEO_ID = /^[A-Za-z0-9_-]{11}$/;

function id() { return crypto.randomUUID(); }
function code() {
    const bytes = crypto.getRandomValues(new Uint8Array(5));
    let c = "";
    for (const b of bytes) c += CODE_ALPHABET[b % CODE_ALPHABET.length];
    return c;
}
function sha(s) { return crypto.createHash("sha256").update(s).digest("hex"); }
function now() { return Date.now(); }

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
        this.sockets = new Map(); // WebSocket -> { user, roomId }
    }

    send(ws, event) {
        if (ws.readyState !== 1) return;
        try { sendFrame(ws, JSON.stringify(event), 1); } catch (_) {}
    }

    sendError(ws, code, message) {
        this.send(ws, { t: "error", code, message });
    }

    broadcast(room, event, exceptWs) {
        for (const [ws] of this.sockets) {
            if (ws === exceptWs) continue;
            const u = this.sockets.get(ws);
            if (u && u.roomId === room.id) this.send(ws, event);
        }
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
            const code = err.code || 4001;
            try {
                ws.write(
                    `HTTP/1.1 401 Unauthorized\r\nConnection: close\r\n\r\n${err.message || "unauthorized"}\r\n`,
                );
            } catch (_) {}
            ws.destroy();
            return;
        }

        ws.user = user;
        this.sockets.set(ws, { user, roomId: null });
        this.send(ws, { t: "welcome", id: user.id, name: user.name });
    }

    leave(ws) {
        const u = this.sockets.get(ws);
        if (!u || !u.roomId) return;
        const room = this.rooms.get(u.roomId);
        if (room) {
            room.members.delete(u.user.id);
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
        u.roomId = null;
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
            case "chat.send":
                await this.chatSend(ws, msg.text);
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

    async chatSend(ws, text) {
        const room = this.roomOf(ws);
        if (!room) return;
        if (typeof text !== "string" || text.length === 0 || text.length > 300) {
            this.sendError(ws, "bad_request", "Pesan harus 1–300 karakter.");
            return;
        }
        const msg = {
            id: id(),
            userId: ws.user.id,
            userName: ws.user.name,
            text: text.replace(/\n/g, " ").trim(),
            ts: now(),
        };
        room.chat.push(msg);
        if (room.chat.length > 100) room.chat = room.chat.slice(-100);
        this.broadcast(room, { t: "room.chat.msg", ...msg }, null);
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
    socket.on("close", () => server.leave(socket));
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

        if (f.opcode === 1 || f.opcode === 0) {
            if (!socket._msg) socket._msg = { opcode: f.opcode, chunks: [] };
            socket._msg.chunks.push(payload);
            if (f.fin) {
                const text = Buffer.concat(socket._msg.chunks).toString("utf8");
                try {
                    const msg = JSON.parse(text);
                    if (!msg || typeof msg !== "object" || typeof msg.t !== "string") throw new Error("bad message");
                    void server.onMessage(socket, msg);
                } catch (_) {
                    server.sendError(socket, "bad_request", "Pesan WebSocket tidak valid.");
                }
                socket._msg = null;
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

httpServer.listen(PORT, () => {
    console.log(`Dengar Bersama WebSocket berjalan di ws://localhost:${PORT}/v1/live`);
});
