// Auvalys-compatible social API (v1), Deno Edge Function for Supabase.
// Deploy: supabase functions deploy utako-api
// Routes (mirroring Auvalys' server 0.5.0):
//   GET    /v1/users/me              PATCH /v1/users/me
//   GET    /v1/usernames/:name       PUT   /v1/users/me/username
//   GET    /v1/users/:id/profile     PUT   /v1/users/me/stats
//   PUT    /v1/users/me/avatar       DELETE /v1/users/me/avatar
//   PUT    /v1/users/me/banner       DELETE /v1/users/me/banner
//   GET    /v1/temu                  POST  /v1/temu
//   GET    /v1/temu/:id              POST  /v1/temu/:id/leave
//   POST   /v1/temu/join             GET   /v1/invites/:code
//   GET    /v1/rooms                 POST  /v1/rooms
import { createClient } from "npm:@supabase/supabase-js@2.45.4";

const CORS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type, if-none-match",
  "Access-Control-Allow-Methods": "GET, POST, PUT, PATCH, DELETE, OPTIONS",
};

function json(status: number, body: unknown, headers: Record<string, string> = {}) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...CORS, "Content-Type": "application/json", ...headers },
  });
}

function fail(status: number, error: string, message = error) {
  return json(status, { error, message });
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: CORS });
  const url = new URL(req.url);
  const rawPath = url.pathname;
  const fnAt = rawPath.indexOf("/utako-api");
  const path = (fnAt >= 0 ? rawPath.slice(fnAt + "/utako-api".length) : rawPath).replace(/^\/v1/, "") || "/";
  const auth = req.headers.get("Authorization") ?? "";
  const supabase = createClient(
    Deno.env.get("SUPABASE_URL")!,
    Deno.env.get("SUPABASE_ANON_KEY")!,
    { global: { headers: { Authorization: auth } }, auth: { persistSession: false } },
  );
  const { data: userData } = await supabase.auth.getUser();
  const user = userData?.user;
  const needUser = () => {
    if (!user) throw { status: 401, error: "unauthorized" };
    return user;
  };
  const rpc = async (name: string, args: Record<string, unknown> = {}) => {
    const { data, error } = await supabase.rpc(name, args);
    if (error) {
      const msg = (error.message ?? "").toLowerCase();
      const code = ["full", "too_many", "taken", "reserved", "too_soon", "not_found", "forbidden", "bad_request", "unauthorized"]
        .find((c) => msg.includes(c)) ?? "server";
      throw { status: code === "not_found" ? 404 : code === "forbidden" ? 403 : code === "unauthorized" ? 401 : code === "bad_request" ? 400 : code === "full" || code === "too_many" || code === "too_soon" ? 409 : 400, error: code, message: error.message };
    }
    return data;
  };
  const upload = async (bucket: "avatars" | "banners", bytes: ArrayBuffer, contentType: string) => {
    const u = needUser();
    const ext = contentType.includes("png") ? "png" : "jpg";
    const key = `${u.id}/${Date.now()}.${ext}`;
    const { error } = await supabase.storage.from(bucket).upload(key, bytes, { contentType, upsert: true });
    if (error) throw { status: 413, error: "too_large", message: error.message };
    const { data } = supabase.storage.from(bucket).getPublicUrl(key);
    return data.publicUrl;
  };

  try {
    let m: RegExpMatchArray | null;
    // ----- users -----
    if (path === "/users/me" && req.method === "GET") return json(200, await rpc("utako_get_my_profile"));
    if (path === "/users/me" && req.method === "PATCH") {
      const body = await req.json().catch(() => ({}));
      return json(200, await rpc("utako_patch_my_profile", { p_body: body }));
    }
    if ((m = path.match(/^\/usernames\/([^/]+)$/)) && req.method === "GET") {
      return json(200, await rpc("utako_username_available", { p_name: decodeURIComponent(m[1]) }));
    }
    if (path === "/users/me/username" && req.method === "PUT") {
      const body = await req.json().catch(() => ({}));
      return json(200, await rpc("utako_set_username", { p_name: String(body.name ?? "") }));
    }
    if ((m = path.match(/^\/users\/([^/]+)\/profile$/)) && req.method === "GET") {
      return json(200, await rpc("utako_public_profile", { p_user: m[1] }));
    }
    if (path === "/users/me/stats" && req.method === "PUT") {
      const body = await req.json().catch(() => ({}));
      return json(200, await rpc("utako_put_stats", { p_body: body }));
    }
    if (path === "/users/me/avatar" && req.method === "PUT") {
      const bytes = await req.arrayBuffer();
      if (bytes.byteLength > 4_000_000) return fail(413, "too_large");
      const link = await upload("avatars", bytes, req.headers.get("content-type") ?? "image/jpeg");
      return json(200, await rpc("utako_patch_my_profile", { p_body: { avatar: link } }));
    }
    if (path === "/users/me/avatar" && req.method === "DELETE") {
      return json(200, await rpc("utako_patch_my_profile", { p_body: { avatar: null } }));
    }
    if (path === "/users/me/banner" && req.method === "PUT") {
      const bytes = await req.arrayBuffer();
      if (bytes.byteLength > 6_000_000) return fail(413, "too_large");
      const link = await upload("banners", bytes, req.headers.get("content-type") ?? "image/jpeg");
      return json(200, await rpc("utako_patch_my_profile", { p_body: { banner: link } }));
    }
    if (path === "/users/me/banner" && req.method === "DELETE") {
      return json(200, await rpc("utako_patch_my_profile", { p_body: { banner: null } }));
    }
    // ----- Titik Temu -----
    if (path === "/temu" && req.method === "GET") return json(200, { rooms: await rpc("utako_temu_list") });
    if (path === "/temu" && req.method === "POST") {
      const body = await req.json().catch(() => ({}));
      return json(201, await rpc("utako_temu_create", { p_name: String(body.name ?? "") }));
    }
    if (path === "/temu/join" && req.method === "POST") {
      const body = await req.json().catch(() => ({}));
      return json(200, await rpc("utako_temu_join", { p_code: String(body.code ?? "") }));
    }
    if ((m = path.match(/^\/temu\/([^/]+)\/leave$/)) && req.method === "POST") {
      return json(200, await rpc("utako_temu_leave", { p_id: m[1] }));
    }
    if ((m = path.match(/^\/temu\/([^/]+)$/)) && req.method === "GET") {
      return json(200, await rpc("utako_temu_get", { p_id: m[1] }));
    }
    if ((m = path.match(/^\/invites\/([^/]+)$/)) && req.method === "GET") {
      const { data } = await supabase.from("temu").select("id,name,invite_code,owner,created_at").eq("invite_code", decodeURIComponent(m[1]).toUpperCase()).maybeSingle();
      if (!data) return fail(404, "not_found");
      return json(200, { id: data.id, name: data.name, inviteCode: data.invite_code, owner: data.owner, createdAt: new Date(data.created_at).getTime() });
    }
    // ----- Dengar Bersama (live rooms) -----
    if (path === "/rooms" && req.method === "GET") {
      needUser();
      const { data, error } = await supabase.from("live_rooms").select("id,code,host,title,is_public,created_at").is("ended_at", null).eq("is_public", true).order("created_at", { ascending: false }).limit(50);
      if (error) throw { status: 500, error: "server", message: error.message };
      return json(200, { rooms: data ?? [] });
    }
    if (path === "/rooms" && req.method === "POST") {
      const u = needUser();
      const body = await req.json().catch(() => ({}));
      const code = Array.from(crypto.getRandomValues(new Uint8Array(5))).map((b) => "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"[b % 32]).join("");
      const { data, error } = await supabase.from("live_rooms").insert({ code, host: u.id, title: String(body.title ?? ""), is_public: Boolean(body.public) }).select("id,code,host,title,is_public,created_at").single();
      if (error) throw { status: 500, error: "server", message: error.message };
      return json(201, { room: data });
    }
    return fail(404, "not_found");
  } catch (e: any) {
    const status = typeof e?.status === "number" ? e.status : 500;
    return fail(status, String(e?.error ?? "server"), String(e?.message ?? "server"));
  }
});
