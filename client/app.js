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
    } else if (type === 'MSG') {
        handleMsg(line);
    } else if (type === 'ACK') {
        handleAck(line);
    } else if (type === 'GROUP_OK') {
        handleGroupOk(line);
    } else if (type === 'ERROR') {
        showError(line.split('|')[1]);
    }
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
    saveSession();                       // a refresh now logs straight back in
    for (const line of state.outbox.values()) transport.send(line);   // resend everything still waiting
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
    $('status').className = online ? 'online' : '';   // green dot when online, red when offline (style.css)
}

function showError(reason) {
    if ($('chatView').hidden) {                                       // on the login screen
        $('loginError').textContent = reason;
        clearSession();                                               // a saved login that fails is forgotten
    }
    else alert(reason);                                               // on the chat screen
}

// Fills the chat list; tapping a name opens that chat
function renderConvos() {
    const list = $('convoList');
    list.innerHTML = '';
    for (const name of sortedConvos()) {
        const last = lastMessageOf(name);
        const li = document.createElement('li');
        if (name === state.current) li.className = 'selected';

        const avatar = document.createElement('span');          // round picture with the first letter
        avatar.className = 'avatar';
        avatar.textContent = name.startsWith('#') ? '#' : name[0].toUpperCase();

        const title = document.createElement('span');
        title.className = 'name';
        title.textContent = name;

        const preview = document.createElement('span');         // the last message, like WhatsApp
        preview.className = 'preview';
        if (last === null) {
            preview.textContent = (name === state.me) ? 'Message yourself' : (name.startsWith('#') ? 'Group' : 'Tap to chat');
        } else {
            const who = (last.from === state.me) ? 'You: ' : (name.startsWith('#') ? last.from + ': ' : '');
            preview.textContent = who + last.text;
        }

        const text = document.createElement('span');
        text.className = 'convo-text';
        text.append(title, preview);
        li.append(avatar, text);
        li.onclick = () => openChat(name);
        list.appendChild(li);
    }
}

// Opens a chat; on a phone this switches from the chat list to the chat screen
function openChat(name) {
    state.current = name;
    $('chatView').classList.add('chat-open');
    renderConvos();
    renderLog();
}

// Phone only: "Chats" button goes back to the list
$('backBtn').onclick = () => $('chatView').classList.remove('chat-open');

// The newest message of one chat (null if it has none yet)
function lastMessageOf(name) {
    let last = null;
    for (const m of state.messages.values()) {
        if (chatNameOf(m) === name && (last === null || sortKey(m) >= sortKey(last))) last = m;
    }
    return last;
}

// Chats with the newest messages first, then the rest alphabetically
function sortedConvos() {
    return [...state.convos].sort((a, b) => {
        const la = lastMessageOf(a), lb = lastMessageOf(b);
        if (la && lb) return sortKey(lb) - sortKey(la);
        if (la || lb) return la ? -1 : 1;
        return a.localeCompare(b);
    });
}
// ===== Reading messages =====

// Splits a line into exactly `count` fields. The text is the LAST field and may itself contain '|',
// so everything after the first (count - 1) bars is glued back together.
function splitFields(line, count) {
    const parts = line.split('|');
    return parts.slice(0, count - 1).concat(parts.slice(count - 1).join('|'));
}

// Which chat a message belongs to: the #group, or the other person in a 1-to-1 chat
function chatNameOf(msg) {
    if (msg.to.startsWith('#')) return msg.to;
    return (msg.from === state.me) ? msg.to : msg.from;
}
// MSG|seq|msgId|from|to|time|text
function handleMsg(line) {
    const f = splitFields(line, 7);
    const msg = { seq: Number(f[1]), msgId: f[2], from: f[3], to: f[4], time: Number(f[5]), text: unpackText(f[6]) };

    // remember the highest seq, so after a reconnect we only ask for newer messages
    if (msg.seq > state.lastSeq) state.lastSeq = msg.seq;

    // duplicate check: already shown -> ignore
    // (a "pending" copy is my own message still waiting; the server's copy replaces it: see Step 11)
    const old = state.messages.get(msg.msgId);
    if (old !== undefined && !old.pending) return;

    state.messages.set(msg.msgId, msg);
    state.convos.add(chatNameOf(msg));      // a new person or group appears in the list automatically
    Perf.onMessage(msg);                    // Mahmoud's latency test (contract section 10)
    renderConvos();
    renderLog();
}
// Shows only the messages of the open chat, oldest first, my waiting messages last
function renderLog() {
    const log = $('chatLog');
    log.innerHTML = '';
    if (state.current === null) return;
    $('chatTitle').textContent = state.current;

    const list = [...state.messages.values()].filter(m => chatNameOf(m) === state.current);
    list.sort((a, b) => sortKey(a) - sortKey(b));

    for (const m of list) {
        const div = document.createElement('div');
        div.className = (m.from === state.me) ? 'msg mine' : 'msg theirs';
        if (m.pending) div.className += ' pending';
        if (m.from !== state.me && m.to.startsWith('#')) {   // in a group, show who wrote it
            const who = document.createElement('small');
            who.textContent = m.from;
            div.appendChild(who);
        }
        div.appendChild(document.createTextNode(m.text));    // always as text, never as HTML
        if (!m.pending) {                                     // the server's time (pending ones have none yet)
            const time = document.createElement('time');
            time.textContent = new Date(m.time).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' });
            div.appendChild(time);
        }
        log.appendChild(div);
    }
    log.scrollTop = log.scrollHeight;     // scroll to the newest message
}

// Saved messages are ordered by seq; pending ones (no seq yet) go last
function sortKey(m) {
    return m.pending ? Number.MAX_SAFE_INTEGER : m.seq;
}
// ===== Sending =====

// Sends a chat message to a user or #group. Returns its msgId (Mahmoud's perf.js uses this).
function sendChat(to, text) {
    const msgId = `${state.me}-${Date.now()}-${counter++}`;
    const line = `MSG|${msgId}|${to}|${packText(text)}`;   // the text is packed so the line stays one line

    state.outbox.set(msgId, line);    // into the waiting box until the server ACKs it
    saveSession();                    // keep the waiting box even if the page is refreshed
    state.messages.set(msgId, { msgId: msgId, from: state.me, to: to, text: text, pending: true }); // show it now, as pending
    transport.send(line);
    renderConvos();                   // my chat moves to the top with this message as its preview
    renderLog();
    return msgId;
}
// Send button (or Enter key) in the chat screen
$('sendForm').onsubmit = (e) => {
    e.preventDefault();                       // stop the browser from reloading the page
    const text = $('messageInput').value;     // sent exactly as typed: spaces and new lines are kept
    if (text.trim() === '' || state.current === null) return;   // nothing typed, or no chat open
    sendChat(state.current, text);
    $('messageInput').value = '';             // clear the box
    growInput();
};

// Laptop: Enter sends, Shift+Enter starts a new line. Phone: the return key starts a new line, "Send" sends.
const touchScreen = window.matchMedia('(pointer: coarse)').matches;
$('messageInput').addEventListener('keydown', (e) => {
    if (e.key === 'Enter' && !e.shiftKey && !touchScreen) {
        e.preventDefault();
        $('sendForm').requestSubmit();
    }
});

// The box grows with the text, up to about 5 lines
function growInput() {
    const box = $('messageInput');
    box.style.height = 'auto';
    box.style.height = Math.min(box.scrollHeight, 120) + 'px';
}
$('messageInput').addEventListener('input', growInput);

// One protocol line cannot hold a real line break, so inside a message's text
// a new line travels as \n and a real backslash as \\; the receiver turns them back.
function packText(text) {
    return text.replace(/\\/g, '\\\\').replace(/\r?\n/g, '\\n');
}
function unpackText(text) {
    return text.replace(/\\(\\|n)/g, (all, c) => (c === 'n' ? '\n' : '\\'));
}
// ACK|msgId|seq : the server saved my message
function handleAck(line) {
    const f = line.split('|');
    state.outbox.delete(f[1]);    // out of the waiting box: it will not be resent
    saveSession();
}
// ===== Groups =====

// "New group" button: asks for a name and members, then sends GROUP|#name|user1,user2
$('newGroupBtn').onclick = () => {
    let name = prompt('Group name (e.g. team):');
    if (name === null || name.trim() === '') return;     // cancelled or empty
    name = name.trim();
    if (!name.startsWith('#')) name = '#' + name;        // group names always start with #
    const members = prompt('Members, separated by commas (e.g. seif,hamza):');
    if (members === null) return;                        // cancelled
    state.creatingGroup = name;                          // remember it: only the creator jumps into the new group
    transport.send(`GROUP|${name}|${members.replace(/\s/g, '')}`);   // remove any spaces
};

// GROUP_OK|#name|members : the group was created
// Every online member gets it; only the creator opens the group, the others just see it in their list
function handleGroupOk(line) {
    const name = line.split('|')[1];
    state.convos.add(name);
    if (name === state.creatingGroup) {
        state.creatingGroup = null;
        openChat(name);           // I created it: open it right away
    }
    renderConvos();
    renderLog();
}

// ===== Stay logged in after a refresh =====
// The login is kept in localStorage: it survives refreshes, new tabs and Safari closing the tab, until "Log out".
// Backup: window.name, which a tab keeps through a refresh even when Safari blocks website storage
// (iPhone setting "Block All Cookies").
// Messages are not stored: after a refresh, LOGIN with lastSeq 0 gets the full history from the server again.

// Saves who I am, which Way I use, and my waiting box (messages not ACKed yet)
function saveSession() {
    if (state.me === null) return;
    const data = JSON.stringify({ me: state.me, pass: state.pass, way: $('protocol').value, outbox: [...state.outbox] });
    try { localStorage.setItem('chatSession', data); } catch (e) { /* storage blocked: the backup below still works */ }
    window.name = 'whatup:' + data;   // backup for this tab
}

function clearSession() {
    try { localStorage.removeItem('chatSession'); } catch (e) { /* nothing saved */ }
    window.name = '';
}

// On page load: if this tab was logged in before the refresh, log straight back in
function restoreSession() {
    let data = null;
    try { data = localStorage.getItem('chatSession'); } catch (e) { /* storage blocked */ }
    if (!data && window.name.startsWith('whatup:')) data = window.name.slice('whatup:'.length); // the backup
    let saved = null;
    try { saved = JSON.parse(data); } catch (e) { /* nothing usable */ }
    if (!saved || !saved.me) return;
    $('username').value = saved.me;
    $('password').value = saved.pass;
    $('protocol').value = saved.way;
    for (const [msgId, line] of saved.outbox || []) state.outbox.set(msgId, line); // resent after LOGIN_OK
    startSession('login');
}

// Log out: forget the saved login and start over at the login screen
$('logoutBtn').onclick = () => {
    clearSession();
    location.reload();
};

restoreSession();
