const url = new URL("ws://localhost:8787/v1/live?token=dev");
const ws = new WebSocket(url);
const msgs = [];
ws.onopen = () =>
  ws.send(
    JSON.stringify({
      t: "room.create",
      name: "Ruang Uji",
      public: true,
      control: "host",
      allowSuggest: false,
    }),
  );
ws.onmessage = (e) => {
  try {
    const m = JSON.parse(e.data);
    console.log(m.t, JSON.stringify(m).slice(0, 220));
  } catch {
    console.log("raw", e.data.slice(0, 200));
  }
  if (e.data.includes("room.created")) {
    setTimeout(() => {
      ws.send(JSON.stringify({ t: "ping", p: "123" }));
      setTimeout(() => ws.close(), 300);
    }, 300);
  }
};
setTimeout(() => process.exit(0), 3000);
