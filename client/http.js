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

    async send(line) {
        const parts = line.split('|');
        const type = parts[0];
        let path, body;

        if (type === 'REGISTER') {
            path = '/register';
            body = parts[1] + '|' + parts[2];
        } else if (type === 'LOGIN') {
            this.user = parts[1];
            this.pass = parts[2];
            this.since = Number(parts[3]);
            path = '/login';
            body = this.user + '|' + this.pass;
        } else if (type === 'MSG') {
            path = '/send';
            body = this.user + '|' + this.pass + '|' + line.slice('MSG|'.length);
        } else if (type === 'GROUP') {
            path = '/group';
            body = this.user + '|' + this.pass + '|' + line.slice('GROUP|'.length);
        } else {
            return;
        }

        try {
            const res = await this.post(path, body);
            setStatus(true);           // the server answered: we are online
            this.deliver(res);
            if (type === 'LOGIN' && res.ok) this.startPolling();
        } catch (e) {
            this.online = false;
            setStatus(false);          // could not reach the server
        }
    },

    deliver(res) {
        const lines = res.text.split(/\r?\n/).filter(l => l !== '');
        if (!res.ok && lines.length === 0) lines.push('ERROR|HTTP ' + res.status);
        lines.forEach(l => this.onLine(l));
    },

    startPolling() {
        if (this.timer === null) this.timer = setTimeout(() => this.poll(), 1000);
    },

    async poll() {
        try {
            const res = await this.post('/poll', this.user + '|' + this.pass + '|' + this.since);
            setStatus(true);           // the server answered: we are online
            if (!this.online) {
                this.online = true;
                this.onOpen();
            }
            res.text.split(/\r?\n/).filter(l => l.startsWith('MSG|')).forEach(l => {
                const seq = Number(l.split('|')[1]);
                if (seq > this.since) this.since = seq;
                this.onLine(l);
            });
        } catch (e) {
            this.online = false;
            setStatus(false);          // could not reach the server
        }
        this.timer = setTimeout(() => this.poll(), 1000);
    },
};
