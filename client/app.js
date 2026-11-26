// Owner: Yara
// Client logic: login, chat list, chat logs, Way 1 (WebSocket), auto-reconnect, no lost or repeated messages.
// app.js only speaks protocol LINES (TEAM_CONTRACT sections 5 and 10).

const state = {
    me: null,               // my username
    pass: null,             // my password (sent again on every reconnect)
    action: 'login',        // what to send when the connection opens: 'register' or 'login'
    lastSeq: 0,             // highest seq I have; sent in LOGIN so the server sends only what I missed
    messages: new Map(),    // msgId -> message; a Map can't hold the same msgId twice
    outbox: new Map(),      // msgId -> line: my "waiting box" of messages not yet ACKed
    convos: new Set(),      // names in the chat list (users and #groups)
    current: null,          // the chat that is open now
};
let transport = null;       // WsTransport (Way 1) or HttpTransport (Way 2, Mahmoud's)
let counter = 0;            // makes each msgId unique

// Short way to find an element by its id, e.g. $('username')
const $ = (id) => document.getElementById(id);
// ===== Way 1: WebSocket transport =====
const WsTransport = {
    ws: null,        // the WebSocket connection
    onOpen: null,    // function to call when connected
    onLine: null,    // function to call for every line from the server

    start(onOpen, onLine) {
        this.onOpen = onOpen;
        this.onLine = onLine;
        this.connect();
    },

    connect() {
        if (this.ws !== null && this.ws.readyState !== WebSocket.CLOSED) return; // already connecting or connected
        const host = location.hostname || 'localhost';
        this.ws = new WebSocket(`ws://${host}:8081`);
        this.ws.onopen = () => { setStatus(true); this.onOpen(); };
        this.ws.onmessage = (e) => this.onLine(e.data);
        this.ws.onclose = () => {
            setStatus(false);
            setTimeout(() => this.connect(), 1000);   // redial after 1 second: no manual refresh needed
        };
    },

    send(line) {
        if (this.ws !== null && this.ws.readyState === WebSocket.OPEN) this.ws.send(line);
        // if not connected, the message just stays in state.outbox and is resent after reconnecting
    },
};
// ===== Protocol logic =====

// Called every time the connection opens: the first time AND after every reconnect
function onOpen() {
    if (state.action === 'register') {
        transport.send(`REGISTER|${state.me}|${state.pass}`);
    } else {
        transport.send(`LOGIN|${state.me}|${state.pass}|${state.lastSeq}`);
    }
}

// Called for every line the server sends
function onLine(line) {
    const type = line.split('|')[0];     // the word before the first |
    if (type === 'REGISTER_OK') {
        state.action = 'login';
        onOpen();                        // account created: now log in with it
    } else if (type === 'LOGIN_OK') {
        handleLoginOk(line);
    } else if (type === 'ERROR') {
        showError(line.split('|')[1]);
    }
    // MSG, ACK and GROUP_OK are added in the next steps
}

// LOGIN_OK|user1,user2,...|#g1,#g2
function handleLoginOk(line) {
    const parts = line.split('|');
    for (const name of (parts[1] + ',' + parts[2]).split(',')) {
        if (name !== '') state.convos.add(name);
    }
    $('loginView').hidden = true;        // switch screens
    $('chatView').hidden = false;
    $('myName').textContent = state.me;
    renderConvos();
}
// ===== Login screen buttons =====
function startSession(action) {
    state.me = $('username').value.trim();
    state.pass = $('password').value;
    state.action = action;
    if (state.me === '' || state.pass === '') {
        showError('Enter a username and password');
        return;
    }
    if (transport === null) {
        // first try: pick Way 1 or Way 2 from the dropdown and connect
        transport = ($('protocol').value === 'http') ? HttpTransport : WsTransport;
        transport.start(onOpen, onLine);
    } else {
        onOpen();   // already connected (e.g. after a wrong password): just try again
    }
}

$('registerBtn').onclick = () => startSession('register');
$('loginBtn').onclick = () => startSession('login');
// ===== Screen helpers =====
function setStatus(online) {
    $('status').textContent = online ? 'online' : 'offline';
}

function showError(reason) {
    if ($('chatView').hidden) $('loginError').textContent = reason;  // on the login screen
    else alert(reason);                                               // on the chat screen
}

// Fills the chat list; tapping a name opens that chat
function renderConvos() {
    const list = $('convoList');
    list.innerHTML = '';
    for (const name of state.convos) {
        const li = document.createElement('li');
        li.textContent = name;
        if (name === state.current) li.className = 'selected';
        li.onclick = () => { state.current = name; renderConvos(); };
        list.appendChild(li);
    }
}