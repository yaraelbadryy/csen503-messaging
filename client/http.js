// Owner: Mahmoud
// Protocol 2 client: HTTP request/response, new messages pulled by polling every 1 second.
// Same interface as WsTransport in app.js, so app.js does not care which protocol is used:
// it hands us protocol LINES and we translate them into HTTP calls (README section 4.2).

const HttpTransport = {
    onOpen: null, onLine: null,
    user: null, pass: null,
    since: 0,          // highest seq received so far (sent in /poll)
    online: false,
    timer: null,

    start(onOpen, onLine) {
        this.onOpen = onOpen;
        this.onLine = onLine;
        this.online = true;
        onOpen();
    },

    async post(path, body) {
        const res = await fetch(path, { method: 'POST', body: body });
        const text = await res.text();
        return { ok: res.ok, status: res.status, text: text };
    },

    send(line) {
        // TODO: translate the client line into an HTTP call, then pass every line of the response body to this.onLine:
        //   REGISTER|u|p       -> POST /register  body u|p
        //   LOGIN|u|p|lastSeq  -> POST /login     body u|p ; remember user, pass, since = lastSeq; start polling (once)
        //   MSG|msgId|to|text  -> POST /send      body user|pass|msgId|to|text
        //   GROUP|#name|list   -> POST /group     body user|pass|#name|list
        //   network error -> this.online = false (the message stays in app.js's outbox)
    },

    async poll() {
        // TODO: every 1000 ms: POST /poll with body user|pass|since
        //   each MSG line in the reply -> update this.since from its seq, this.onLine(line)
        //   fetch fails -> this.online = false
        //   success after being offline -> this.online = true; this.onOpen()  (re-login, so app.js resends its outbox)
    },
};
