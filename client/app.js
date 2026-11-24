// Owner: Yara
// Client logic: login, conversations, distinct chat logs, WebSocket transport, auto-reconnect, no loss, no duplicates.
// app.js only speaks protocol LINES (README section 4.1). Both transports share one interface:
//   transport.start(onOpen, onLine)  -> connect; call onOpen() when ready, onLine(line) for each line from the server
//   transport.send(line)             -> send one client line (returns nothing; may silently fail when offline)

const state = {
    me: null, pass: null,
    action: 'login',        // 'register' or 'login' (what to send when the connection opens)
    lastSeq: 0,             // highest seq received; sent in LOGIN so the server sends only what we missed
    messages: new Map(),    // msgId -> message object; the Map makes duplicates impossible
    outbox: new Map(),      // msgId -> line, sent but not yet ACKed; resent after every (re)login
    convos: new Set(),      // usernames and #groups shown in the conversation list
    current: null,          // open conversation
};
let transport = null;
let counter = 0;

// ---------- Protocol 1 transport: WebSocket ----------
const WsTransport = {
    ws: null, onOpen: null, onLine: null,
    start(onOpen, onLine) {
        this.onOpen = onOpen;
        this.onLine = onLine;
        this.connect();
    },
    connect() {
        // TODO: this.ws = new WebSocket(`ws://${location.hostname}:8081`);
        //       onopen -> show "online", this.onOpen()
        //       onmessage -> this.onLine(e.data)
        //       onclose -> show "offline", setTimeout(() => this.connect(), 1000)   // auto-reconnect, no manual refresh
    },
    send(line) {
        // TODO: send only if this.ws is OPEN (otherwise the message just waits in state.outbox)
    },
};

// ---------- protocol logic ----------
function onOpen() {
    // TODO: send REGISTER|me|pass   or   LOGIN|me|pass|lastSeq   depending on state.action
}

function onLine(line) {
    // TODO: switch on the type (text before the first '|'):
    //   REGISTER_OK -> state.action = 'login'; send LOGIN
    //   LOGIN_OK|users|groups -> show chat view, fill state.convos, resend every line in state.outbox
    //   MSG|seq|msgId|from|to|time|text -> parse (split with limit 7); if new msgId: store it, update lastSeq,
    //        add an unknown user/#group to convos, call Perf.onMessage(msg), render()
    //   ACK|msgId|seq -> state.outbox.delete(msgId); mark it sent; render()
    //   GROUP_OK|#name|members -> add to convos, open it
    //   ERROR|reason -> show the reason
}

/** Sends a chat message to a user or #group. Returns its msgId (perf.js uses this). */
function sendChat(to, text) {
    // TODO: msgId = `${state.me}-${Date.now()}-${counter++}`; line = `MSG|${msgId}|${to}|${text}`;
    //       state.outbox.set(msgId, line); show it as "pending"; transport.send(line); return msgId;
}

function render() {
    // TODO: conversation list + the log of state.current only:
    //   user X: messages between me and X;  group #G: messages with to === '#G';  sort by seq, pending ones last
}

function createGroup() {
    // TODO: ask for a name (must start with #) and members (comma separated) -> transport.send(`GROUP|${name}|${members}`)
}

// TODO: Register / Login buttons: read inputs, set state.me/pass/action,
//       transport = (protocol select === 'http') ? HttpTransport : WsTransport; transport.start(onOpen, onLine)

// iPhone Safari closes sockets when the page is in the background: reconnect as soon as it is visible again.
document.addEventListener('visibilitychange', () => {
    // TODO: if visible and using WebSocket and the socket is not OPEN -> WsTransport.connect()
});
